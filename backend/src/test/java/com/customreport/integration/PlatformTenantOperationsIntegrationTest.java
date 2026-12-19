/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.integration;

import com.customreport.common.TenantContext;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DisplayName("P2-01 平台租户运营与套餐配额")
class PlatformTenantOperationsIntegrationTest extends AbstractIntegrationTest {

    private static final String OPERATOR_NAME = "platform-tenant-operations-it";
    private static final String TEMP_PASSWORD_PATTERN =
        "^(?=.*[A-Z])(?=.*[a-z])(?=.*\\d)(?=.*[!@#$%*\\-_=+]).{16}$";

    @Autowired private ObjectMapper objectMapper;
    @Autowired private PlatformTransactionManager transactionManager;

    @AfterEach
    void cleanPlatformOperationsAudit() {
        TransactionTemplate committed = new TransactionTemplate(transactionManager);
        committed.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        committed.executeWithoutResult(status -> jdbcTemplate.update(
            "DELETE FROM sys_tenant_operation_log WHERE operator_name = ?", OPERATOR_NAME));
    }

    @Test
    @DisplayName("匿名、普通用户和普通超级管理员不能访问平台运营接口")
    void shouldRejectNonPlatformPrincipals() throws Exception {
        mockMvc.perform(get("/api/v1/platform/plans"))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code").value(401));

        mockMvc.perform(get("/api/v1/platform/plans")
                .with(authentication(login(2L, "ordinary-user", List.of("USER")))))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value(403));

        mockMvc.perform(get("/api/v1/platform/plans")
                .with(authentication(login(3L, "tenant-admin", List.of("SUPER_ADMIN")))))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value(403));
    }

    @Test
    @DisplayName("平台角色还必须位于 default 平台租户")
    void shouldRequirePlatformTenantAsWellAsRole() throws Exception {
        TenantContext.set(8700L, "it-platform-guard");
        mockMvc.perform(get("/api/v1/platform/plans")
                .with(authentication(platformAuthentication())))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value(403));
    }

    @Test
    @DisplayName("开通租户生成一次性密码、默认角色、订阅和五类配额")
    void shouldProvisionTenantWithOperationalBaseline() throws Exception {
        String code = uniqueCode("provision");
        MvcResult result = provision(code)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(0))
            .andExpect(jsonPath("$.data.tenantCode").value(code))
            .andExpect(jsonPath("$.data.temporaryPassword").isString())
            .andReturn();

        JsonNode data = json(result).path("data");
        long tenantId = data.path("tenantId").asLong();
        String temporaryPassword = data.path("temporaryPassword").asText();
        assertThat(tenantId).isPositive();
        assertThat(temporaryPassword).matches(TEMP_PASSWORD_PATTERN);

        Map<String, Object> admin = jdbcTemplate.queryForMap("""
            SELECT id, username, password_hash, password_change_required
            FROM sys_user WHERE tenant_id = ?
            """, tenantId);
        assertThat(admin.get("username")).isEqualTo("tenant-admin-" + code.substring(code.length() - 6));
        assertThat((String) admin.get("password_hash"))
            .startsWith("$2")
            .isNotEqualTo(temporaryPassword);
        assertThat(admin.get("password_change_required")).isEqualTo(true);

        assertThat(count("SELECT COUNT(*) FROM sys_role WHERE tenant_id = ?", tenantId))
            .isEqualTo(4L);
        assertThat(count("""
            SELECT COUNT(*) FROM sys_user_role ur
            JOIN sys_role r ON r.id = ur.role_id AND r.tenant_id = ur.tenant_id
            WHERE ur.tenant_id = ? AND r.code = 'SUPER_ADMIN'
            """, tenantId)).isEqualTo(1L);
        assertThat(count("""
            SELECT COUNT(*) FROM sys_tenant_subscription
            WHERE tenant_id = ? AND status = 'ACTIVE'
            """, tenantId)).isEqualTo(1L);
        assertThat(count("SELECT COUNT(*) FROM sys_tenant_quota WHERE tenant_id = ?", tenantId))
            .isEqualTo(5L);

        mockMvc.perform(get("/api/v1/platform/tenants/{id}", tenantId)
                .with(authentication(platformAuthentication())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.subscription.planCode").value("PROFESSIONAL"))
            .andExpect(jsonPath("$.data.features.length()").value(10))
            .andExpect(jsonPath("$.data.quotas.length()").value(5));
    }

    @Test
    @DisplayName("平台租户禁止停用、禁用和注销")
    void shouldProtectPlatformTenantLifecycle() throws Exception {
        for (String target : List.of("SUSPENDED", "DISABLED", "DEREGISTERED")) {
            mockMvc.perform(put("/api/v1/platform/tenants/1/lifecycle")
                    .with(authentication(platformAuthentication()))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(jsonBody(Map.of(
                        "targetStatus", target,
                        "reason", "platform tenant protection test"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(409));
        }

        Map<String, Object> tenant = jdbcTemplate.queryForMap(
            "SELECT status, lifecycle_status FROM sys_tenant WHERE id = 1");
        assertThat(tenant.get("status")).isEqualTo(1);
        assertThat(tenant.get("lifecycle_status")).isEqualTo("ACTIVE");
    }

    @Test
    @DisplayName("生命周期变更成功，注销后记录 30 天恢复期限")
    void shouldChangeLifecycleAndRecordRestoreDeadline() throws Exception {
        String code = uniqueCode("lifecycle");
        MvcResult provisioned = provision(code)
            .andExpect(status().isOk())
            .andReturn();
        long tenantId = json(provisioned).path("data").path("tenantId").asLong();

        mockMvc.perform(put("/api/v1/platform/tenants/{id}/lifecycle", tenantId)
                .with(authentication(platformAuthentication()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonBody(Map.of(
                    "targetStatus", "SUSPENDED",
                    "reason", "billing review"))))
            .andExpect(status().isOk());

        mockMvc.perform(put("/api/v1/platform/tenants/{id}/lifecycle", tenantId)
                .with(authentication(platformAuthentication()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonBody(Map.of(
                    "targetStatus", "DEREGISTERED",
                    "reason", "customer cancellation"))))
            .andExpect(status().isOk());

        Map<String, Object> tenant = jdbcTemplate.queryForMap("""
            SELECT status, lifecycle_status, deregistered_at, restore_deadline, deregister_reason
            FROM sys_tenant WHERE id = ?
            """, tenantId);
        assertThat(tenant.get("status")).isEqualTo(0);
        assertThat(tenant.get("lifecycle_status")).isEqualTo("DEREGISTERED");
        assertThat(tenant.get("deregister_reason")).isEqualTo("customer cancellation");
        LocalDateTime deregisteredAt = ((Timestamp) tenant.get("deregistered_at")).toLocalDateTime();
        LocalDateTime restoreDeadline = ((Timestamp) tenant.get("restore_deadline")).toLocalDateTime();
        assertThat(Duration.between(deregisteredAt, restoreDeadline).toDays()).isEqualTo(30);
    }

    @Test
    @DisplayName("同租户同幂等键重复记账只落一条并返回相同 ID")
    void shouldDeduplicateLedgerByIdempotencyKey() throws Exception {
        String key = "ledger-" + UUID.randomUUID();
        Map<String, Object> request = Map.of(
            "idempotencyKey", key,
            "entryType", "CHARGE",
            "amount", 128.50,
            "currency", "CNY",
            "businessTime", LocalDateTime.now().withNano(0).toString(),
            "description", "annual subscription");

        long firstId = createLedger(key, request).path("data").path("id").asLong();
        long secondId = createLedger(key, request).path("data").path("id").asLong();

        assertThat(firstId).isPositive();
        assertThat(secondId).isEqualTo(firstId);
        assertThat(count("""
            SELECT COUNT(*) FROM sys_tenant_ledger
            WHERE tenant_id = 1 AND idempotency_key = ?
            """, key)).isEqualTo(1L);

        mockMvc.perform(get("/api/v1/platform/tenants/1/ledger/page")
                .with(authentication(platformAuthentication()))
                .param("pageNum", "1")
                .param("pageSize", "20"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.records[0].id").value(firstId))
            .andExpect(jsonPath("$.data.records[0].idempotencyKey").value(key));
    }

    @Test
    @DisplayName("五类配额可查询和全量更新，低于当前用量返回 409")
    void shouldReadUpdateAndProtectQuotaFloor() throws Exception {
        List<Map<String, Object>> quotas = jdbcTemplate.queryForList("""
            SELECT quota_key, quota_limit FROM sys_tenant_quota
            WHERE tenant_id = 1 ORDER BY quota_key
            """);
        assertThat(quotas).hasSize(5);

        Map<String, Object> highLimits = quotaBody(500L, 50L, 2000L, 500L, 500L);
        mockMvc.perform(put("/api/v1/platform/tenants/1/quotas")
                .with(authentication(platformAuthentication()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonBody(highLimits)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(5));

        assertThat(jdbcTemplate.queryForObject(
            "SELECT quota_limit FROM sys_tenant_quota WHERE tenant_id = 1 AND quota_key = 'users'",
            Long.class)).isEqualTo(500L);

        long usedUsers = jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM sys_user WHERE tenant_id = 1", Long.class);
        assertThat(usedUsers).isPositive();
        Map<String, Object> belowUsage = quotaBody(usedUsers - 1, 50L, 2000L, 500L, 500L);
        mockMvc.perform(put("/api/v1/platform/tenants/1/quotas")
                .with(authentication(platformAuthentication()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonBody(belowUsage)))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value(409));
    }

    @Test
    @DisplayName("失败与成功的平台操作都产生独立可查询审计")
    void shouldPersistSuccessAndFailureAudit() throws Exception {
        String duplicateCode = uniqueCode("audit");
        provision(duplicateCode).andExpect(status().isOk());

        provision(duplicateCode)
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value(409));

        mockMvc.perform(get("/api/v1/platform/tenants/1/audit-logs")
                .with(authentication(platformAuthentication()))
                .param("action", "TENANT_PROVISION")
                .param("result", "FAILURE")
                .param("pageNum", "1")
                .param("pageSize", "20"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.records[0].operatorName").value(OPERATOR_NAME))
            .andExpect(jsonPath("$.data.records[0].result").value("FAILURE"))
            .andExpect(jsonPath("$.data.records[0].errorMessage").isString());

        mockMvc.perform(get("/api/v1/platform/tenants/1/audit-logs")
                .with(authentication(platformAuthentication()))
                .param("action", "TENANT_PROVISION")
                .param("result", "SUCCESS")
                .param("pageNum", "1")
                .param("pageSize", "20"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.total").value(1))
            .andExpect(jsonPath("$.data.records[0].result").value("SUCCESS"));
    }

    @Test
    @DisplayName("租户列表、套餐和版本化平台接口可访问")
    void shouldListTenantsAndPlansThroughVersionedApi() throws Exception {
        mockMvc.perform(get("/api/v1/platform/tenants")
                .with(authentication(platformAuthentication()))
                .param("pageNum", "1")
                .param("pageSize", "20"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.total").isNumber())
            .andExpect(jsonPath("$.data.pageNum").value(1));

        mockMvc.perform(get("/api/v1/platform/plans")
                .with(authentication(platformAuthentication())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].quotas.length()").value(5))
            .andExpect(jsonPath("$.data[0].features").isArray());
    }

    private org.springframework.test.web.servlet.ResultActions provision(String code)
            throws Exception {
        String suffix = code.substring(code.length() - 6);
        return mockMvc.perform(post("/api/v1/platform/tenants")
            .with(authentication(platformAuthentication()))
            .contentType(MediaType.APPLICATION_JSON)
            .content(jsonBody(Map.of(
                "code", code,
                "name", "Integration tenant " + suffix,
                "planId", professionalPlanId(),
                "adminUsername", "tenant-admin-" + suffix,
                "adminRealName", "Tenant Integration Admin",
                "adminEmail", suffix + "@example.test"))));
    }

    private JsonNode createLedger(String key, Map<String, Object> request) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/platform/tenants/1/ledger")
                .with(authentication(platformAuthentication()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonBody(request)))
            .andExpect(status().isOk())
            .andReturn();
        return json(result);
    }

    private Authentication platformAuthentication() {
        return login(1L, OPERATOR_NAME, List.of("PLATFORM_OPERATOR"));
    }

    private Authentication login(Long userId, String username, List<String> roles) {
        com.customreport.security.LoginUser user = new com.customreport.security.LoginUser();
        user.setUserId(userId);
        user.setUsername(username);
        user.setRoles(roles);
        user.setEnabled(true);
        user.setTenantId(TenantContext.requireTenantId());
        user.setTenantCode(TenantContext.requireScope().tenantCode());
        return new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
            user, null, user.getAuthorities());
    }

    private Long professionalPlanId() {
        return jdbcTemplate.queryForObject(
            "SELECT id FROM sys_tenant_plan WHERE code = 'PROFESSIONAL'", Long.class);
    }

    private Map<String, Object> quotaBody(long users, long datasources, long reports,
                                          long dashboards, long schedules) {
        return Map.of(
            "users", users,
            "datasources", datasources,
            "reports", reports,
            "dashboards", dashboards,
            "schedules", schedules);
    }

    private String jsonBody(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }

    private JsonNode json(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private long count(String sql, Object... args) {
        Long value = jdbcTemplate.queryForObject(sql, Long.class, args);
        return value == null ? 0 : value;
    }

    private String uniqueCode(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
    }
}
