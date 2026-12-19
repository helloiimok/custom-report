/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.integration;

import com.customreport.common.CryptoUtil;
import com.customreport.common.TenantContext;
import com.customreport.security.LoginUser;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 部署级密钥轮换的安全和事务验收。
 */
@DisplayName("CR-P0-01 部署级加密密钥轮换")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class EncryptionRotationIntegrationTest extends AbstractIntegrationTest {

    private static final long SECOND_TENANT_ID = 8901L;
    private static final String SECOND_TENANT_CODE = "it-encryption-8901";
    private static final long TENANT_ADMIN_ID = 89011L;
    private static final String LEGACY_SECRET = "legacy-crypto-secret-for-it-01";

    @Autowired private CryptoUtil crypto;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private PlatformTransactionManager transactionManager;
    @Value("${spring.datasource.url}") private String jdbcUrl;
    @Value("${spring.datasource.username}") private String dbUsername;
    @Value("${spring.datasource.password}") private String dbPassword;

    private Long tenantDatasourceId;
    private Long integrationAppId;
    private Long aiConfigId;
    private Long auditBaselineId;

    @BeforeEach
    void createCrossTenantFixtures() {
        auditBaselineId = jdbcTemplate.queryForObject(
            "SELECT COALESCE(MAX(id), 0) FROM audit_log", Long.class);
        jdbcTemplate.execute("""
            SELECT setval(
                pg_get_serial_sequence('ai_model_config', 'id'),
                (SELECT COALESCE(MAX(id), 1) FROM ai_model_config),
                true
            )
            """);

        // 共享测试库可能包含真实环境遗留密文和不可达数据源。仅在当前回滚事务内
        // 统一成可解密的历史密文，并禁用既有数据源，避免测试触碰外部网络。
        String baselineCiphertext = legacyEncrypt("rotation-existing-secret", LEGACY_SECRET);
        jdbcTemplate.update(
            "UPDATE datasource SET status = 0, password_enc = ?", baselineCiphertext);
        jdbcTemplate.update(
            "UPDATE integration_app SET app_secret_enc = ?", baselineCiphertext);
        jdbcTemplate.update("""
            UPDATE ai_model_config
            SET api_key_enc = CASE
                WHEN api_key_enc IS NULL OR api_key_enc = '' THEN NULL
                ELSE ?
            END
            """, baselineCiphertext);

        jdbcTemplate.update("""
            INSERT INTO sys_tenant (id, code, name, status, created_at, updated_at)
            VALUES (?, ?, ?, 1, NOW(), NOW())
            ON CONFLICT (id) DO UPDATE SET status = 1, updated_at = NOW()
            """, SECOND_TENANT_ID, SECOND_TENANT_CODE, "Encryption rotation tenant");
        ensureTenantOperationsFixture(SECOND_TENANT_ID, SECOND_TENANT_CODE);

        tenantDatasourceId = jdbcTemplate.queryForObject("""
            INSERT INTO datasource
                (tenant_id, name, db_type, jdbc_url, username, password_enc, driver_class,
                 max_pool_size, status, created_at, updated_at)
            VALUES (?, ?, 'postgresql', ?, ?, ?, 'org.postgresql.Driver',
                    2, 1, NOW(), NOW())
            RETURNING id
            """, Long.class, SECOND_TENANT_ID,
            "rotation-ds-" + UUID.randomUUID(), jdbcUrl, dbUsername,
            legacyEncrypt(dbPassword, LEGACY_SECRET));

        integrationAppId = jdbcTemplate.queryForObject("""
            INSERT INTO integration_app
                (tenant_id, name, app_key, app_secret_enc, status, rate_limit_per_min,
                 created_at, updated_at)
            VALUES (?, 'rotation-app', ?, ?, 1, 60, NOW(), NOW())
            RETURNING id
            """, Long.class, SECOND_TENANT_ID, "rotation_" + UUID.randomUUID(),
            legacyEncrypt("app-secret-value", LEGACY_SECRET));

        aiConfigId = jdbcTemplate.queryForObject("""
            INSERT INTO ai_model_config
                (tenant_id, enabled, provider, api_key_enc, model, temperature,
                 max_tokens, timeout_seconds, created_at, updated_at)
            VALUES (?, FALSE, 'builtin', ?, 'rotation-model', 0.20,
                    1200, 45, NOW(), NOW())
            RETURNING id
            """, Long.class, SECOND_TENANT_ID,
            legacyEncrypt("api-key-value", LEGACY_SECRET));
    }

    @AfterEach
    void cleanEncryptionAudit() {
        TransactionTemplate committed = new TransactionTemplate(transactionManager);
        committed.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        committed.executeWithoutResult(status -> jdbcTemplate.update("""
            DELETE FROM audit_log
            WHERE action = 'ENCRYPTION_ROTATE' AND id > ?
            """, auditBaselineId));
    }

    @Test
    @DisplayName("匿名 401，普通用户 403，其他租户管理员不能执行部署级轮换")
    void shouldRequirePlatformSuperAdmin() throws Exception {
        mockMvc.perform(get("/api/v1/admin/encryption/status"))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code").value(401));
        mockMvc.perform(post("/api/v1/admin/encryption/rotate"))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code").value(401));

        Authentication ordinary = login(89012L, "rotation-ordinary", List.of("USER"));
        mockMvc.perform(get("/api/v1/admin/encryption/status")
                .with(authentication(ordinary)))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value(403));
        mockMvc.perform(post("/api/v1/admin/encryption/rotate")
                .with(authentication(ordinary)))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value(403));

        Authentication tenantAdmin = login(
            TENANT_ADMIN_ID, "rotation-tenant-admin", List.of("SUPER_ADMIN"));
        TenantContext.set(SECOND_TENANT_ID, SECOND_TENANT_CODE);
        mockMvc.perform(get("/api/v1/admin/encryption/status")
                .with(authentication(tenantAdmin)))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value(403));
        mockMvc.perform(post("/api/v1/admin/encryption/rotate")
                .with(authentication(tenantAdmin)))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value(403));
    }

    @Test
    @DisplayName("状态接口标记不可解密记录并阻止轮换，且不泄露密文")
    void shouldReportUnreadableCiphertextWithoutLeakingIt() throws Exception {
        String unreadable = "SM4:" + Base64.getEncoder().encodeToString(new byte[32]);
        jdbcTemplate.update(
            "UPDATE datasource SET password_enc = ? WHERE id = ?",
            unreadable, tenantDatasourceId);

        MvcResult result = mockMvc.perform(get("/api/v1/admin/encryption/status")
                .with(authentication(platformAdminAuthentication())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.rotationBlocked").value(true))
            .andExpect(jsonPath("$.data.datasourceUnreadable").value(
                org.hamcrest.Matchers.greaterThanOrEqualTo(1)))
            .andReturn();

        String response = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(response)
            .contains("\"decryptable\":false")
            .doesNotContain(unreadable)
            .doesNotContain("passwordEnc")
            .doesNotContain("appSecretEnc")
            .doesNotContain("apiKeyEnc");
    }

    @Test
    @DisplayName("平台管理员一次轮换三张表的全部租户密文")
    void shouldRotateAllTenantsAcrossAllEncryptedTables() throws Exception {
        long defaultDatasourceId = createDefaultTenantDatasource();
        jdbcTemplate.update("""
            INSERT INTO integration_app
                (tenant_id, name, app_key, app_secret_enc, status, rate_limit_per_min,
                 created_at, updated_at)
            VALUES (1, 'rotation-default-app', ?, ?, 1, 60, NOW(), NOW())
            """, "rot_def_" + UUID.randomUUID().toString().replace("-", ""),
            legacyEncrypt("default-app-secret", LEGACY_SECRET));
        jdbcTemplate.update("""
            INSERT INTO ai_model_config
                (tenant_id, enabled, provider, api_key_enc, model, temperature,
                 max_tokens, timeout_seconds, created_at, updated_at)
            VALUES (1, FALSE, 'builtin', ?, 'default-rotation-model', 0.20,
                    1200, 45, NOW(), NOW())
            """, legacyEncrypt("default-api-key", LEGACY_SECRET));

        String prefix = "SM4:v2:" + crypto.activeKeyId() + ":";

        MvcResult result = mockMvc.perform(post("/api/v1/admin/encryption/rotate")
                .with(authentication(platformAdminAuthentication())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(0))
            .andExpect(jsonPath("$.data.datasourceCount").isNumber())
            .andExpect(jsonPath("$.data.integrationAppCount").isNumber())
            .andExpect(jsonPath("$.data.aiModelCount").isNumber())
            .andExpect(jsonPath("$.data.activeKeyId").doesNotExist())
            .andReturn();

        JsonNode data = objectMapper.readTree(
            result.getResponse().getContentAsString(StandardCharsets.UTF_8)).path("data");
        assertThat(data.path("datasourceCount").asLong())
            .isEqualTo(count("SELECT COUNT(*) FROM datasource"));
        assertThat(data.path("integrationAppCount").asLong())
            .isEqualTo(count("SELECT COUNT(*) FROM integration_app"));
        assertThat(data.path("aiModelCount").asLong())
            .isEqualTo(count("SELECT COUNT(*) FROM ai_model_config"));

        assertThat(encryptedValues("datasource", "password_enc"))
            .allMatch(value -> value.startsWith(prefix));
        assertThat(encryptedValues("integration_app", "app_secret_enc"))
            .allMatch(value -> value.startsWith(prefix));
        assertThat(encryptedValues("ai_model_config", "api_key_enc"))
            .filteredOn(value -> value != null && !value.isBlank())
            .allMatch(value -> value.startsWith(prefix));

        assertThat(encryptedValue("datasource", "password_enc", defaultDatasourceId))
            .startsWith(prefix);
        assertThat(encryptedValue("datasource", "password_enc", tenantDatasourceId))
            .startsWith(prefix);
        assertThat(encryptedValue("integration_app", "app_secret_enc", integrationAppId))
            .startsWith(prefix);
        assertThat(encryptedValue("ai_model_config", "api_key_enc", aiConfigId))
            .startsWith(prefix);

        assertThat(crypto.decrypt(
            encryptedValue("datasource", "password_enc", tenantDatasourceId)))
            .isEqualTo(dbPassword);
        assertThat(crypto.decrypt(
            encryptedValue("integration_app", "app_secret_enc", integrationAppId)))
            .isEqualTo("app-secret-value");
        assertThat(crypto.decrypt(
            encryptedValue("ai_model_config", "api_key_enc", aiConfigId)))
            .isEqualTo("api-key-value");

        Map<String, Object> audit = jdbcTemplate.queryForMap("""
            SELECT request_payload::text AS payload, error_message
            FROM audit_log
            WHERE action = 'ENCRYPTION_ROTATE'
            ORDER BY id DESC LIMIT 1
            """);
        String auditText = String.valueOf(audit.get("payload"));
        assertThat(audit.get("error_message")).isNull();
        assertThat(auditText)
            .doesNotContain(crypto.activeKeyId())
            .doesNotContain(dbPassword)
            .doesNotContain("app-secret-value")
            .doesNotContain("api-key-value")
            .doesNotContain(LEGACY_SECRET)
            .doesNotContain("jdbc:postgresql:")
            .doesNotContain("password=should-not-leak");
    }

    @Test
    @DisplayName("任一数据源连接失败时三张表的密文全部保持不变")
    void shouldLeaveEveryCiphertextUntouchedWhenPreflightFails() throws Exception {
        Long failingDatasourceId = jdbcTemplate.queryForObject("""
            INSERT INTO datasource
                (tenant_id, name, db_type, jdbc_url, username, password_enc, driver_class,
                 max_pool_size, status, created_at, updated_at)
            VALUES (?, 'rotation-failing-ds', 'postgresql', ?, ?, ?,
                    'org.postgresql.Driver', 1, 0, NOW(), NOW())
            RETURNING id
            """, Long.class, SECOND_TENANT_ID,
            "jdbc:postgresql://127.0.0.1:1/unreachable_rotation_test",
            dbUsername, legacyEncrypt(dbPassword, LEGACY_SECRET));

        jdbcTemplate.update("""
            INSERT INTO datasource
                (tenant_id, name, db_type, jdbc_url, username, password_enc, driver_class,
                 max_pool_size, status, created_at, updated_at)
            VALUES (1, 'rotation-enabled-failing-ds', 'postgresql', ?, ?, ?,
                    'org.postgresql.Driver', 1, 1, NOW(), NOW())
            """,
            "jdbc:postgresql://127.0.0.1:1/unreachable_rotation_test",
            dbUsername, legacyEncrypt(dbPassword, LEGACY_SECRET));

        long defaultDatasourceId = createDefaultTenantDatasource();
        Map<String, String> before = Map.of(
            "dsDefault", encryptedValue("datasource", "password_enc", defaultDatasourceId),
            "dsTenant", encryptedValue("datasource", "password_enc", tenantDatasourceId),
            "dsFailing", encryptedValue("datasource", "password_enc", failingDatasourceId),
            "app", encryptedValue("integration_app", "app_secret_enc", integrationAppId),
            "ai", encryptedValue("ai_model_config", "api_key_enc", aiConfigId)
        );

        mockMvc.perform(post("/api/v1/admin/encryption/rotate")
                .with(authentication(platformAdminAuthentication())))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value(409));

        assertThat(encryptedValue("datasource", "password_enc", defaultDatasourceId))
            .isEqualTo(before.get("dsDefault"));
        assertThat(encryptedValue("datasource", "password_enc", tenantDatasourceId))
            .isEqualTo(before.get("dsTenant"));
        assertThat(encryptedValue("datasource", "password_enc", failingDatasourceId))
            .isEqualTo(before.get("dsFailing"));
        assertThat(encryptedValue("integration_app", "app_secret_enc", integrationAppId))
            .isEqualTo(before.get("app"));
        assertThat(encryptedValue("ai_model_config", "api_key_enc", aiConfigId))
            .isEqualTo(before.get("ai"));

        Map<String, Object> failure = jdbcTemplate.queryForMap("""
            SELECT request_payload::text AS payload, error_message
            FROM audit_log
            WHERE action = 'ENCRYPTION_ROTATE' AND status = 0
            ORDER BY id DESC LIMIT 1
            """);
        assertThat(failure.get("error_message")).isEqualTo("业务异常[code=409]");
        String failureText = String.valueOf(failure.get("payload"));
        assertThat(failureText)
            .doesNotContain(crypto.activeKeyId())
            .doesNotContain(dbPassword)
            .doesNotContain(LEGACY_SECRET)
            .doesNotContain("jdbc:postgresql:")
            .doesNotContain("unreachable_rotation_test");

        jdbcTemplate.update("DELETE FROM datasource WHERE id = ?", failingDatasourceId);
    }

    private long createDefaultTenantDatasource() {
        return jdbcTemplate.queryForObject("""
            INSERT INTO datasource
                (tenant_id, name, db_type, jdbc_url, username, password_enc, driver_class,
                 max_pool_size, status, created_at, updated_at)
            VALUES (1, ?, 'postgresql', ?, ?, ?, 'org.postgresql.Driver',
                    2, 1, NOW(), NOW())
            RETURNING id
            """, Long.class,
            "rotation-ds-default-" + UUID.randomUUID(), jdbcUrl, dbUsername,
            legacyEncrypt(dbPassword, LEGACY_SECRET));
    }

    private Authentication platformAdminAuthentication() {
        LoginUser user = new LoginUser();
        user.setUserId(1L);
        user.setUsername("admin");
        user.setRoles(List.of("SUPER_ADMIN"));
        user.setTenantId(TenantContext.DEFAULT_TENANT_ID);
        user.setTenantCode(TenantContext.DEFAULT_TENANT_CODE);
        user.setEnabled(true);
        return new UsernamePasswordAuthenticationToken(
            user, null, user.getAuthorities());
    }

    private Authentication login(long userId, String username, List<String> roles) {
        LoginUser user = new LoginUser();
        user.setUserId(userId);
        user.setUsername(username);
        user.setRoles(roles);
        user.setEnabled(true);
        return new UsernamePasswordAuthenticationToken(
            user, null, user.getAuthorities());
    }

    private String encryptedValue(String table, String column, long id) {
        return jdbcTemplate.queryForObject(
            "SELECT " + column + " FROM " + table + " WHERE id = ?", String.class, id);
    }

    private List<String> encryptedValues(String table, String column) {
        return jdbcTemplate.queryForList(
            "SELECT " + column + " FROM " + table + " ORDER BY id", String.class);
    }

    private Long count(String sql) {
        return jdbcTemplate.queryForObject(sql, Long.class);
    }

    private String legacyEncrypt(String plain, String secret) {
        try {
            byte[] key = new byte[16];
            byte[] src = secret.getBytes(StandardCharsets.UTF_8);
            System.arraycopy(src, 0, key, 0, Math.min(src.length, key.length));
            byte[] iv = new byte[16];
            java.util.Arrays.fill(iv, (byte) 11);
            Cipher cipher = Cipher.getInstance("SM4/CBC/PKCS7Padding", "BC");
            cipher.init(Cipher.ENCRYPT_MODE,
                new SecretKeySpec(key, "SM4"), new IvParameterSpec(iv));
            byte[] ciphertext = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            byte[] payload = new byte[iv.length + ciphertext.length];
            System.arraycopy(iv, 0, payload, 0, iv.length);
            System.arraycopy(ciphertext, 0, payload, iv.length, ciphertext.length);
            return "SM4:" + Base64.getEncoder().encodeToString(payload);
        } catch (Exception e) {
            throw new IllegalStateException("测试密文生成失败", e);
        }
    }
}
