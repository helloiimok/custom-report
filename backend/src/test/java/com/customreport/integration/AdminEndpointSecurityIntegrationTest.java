/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.integration;

import com.customreport.common.CryptoUtil;
import com.customreport.security.LoginUser;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AdminEndpointSecurityIntegrationTest extends AbstractIntegrationTest {

    private static final long ORDINARY_USER_ID = 92001L;
    private static final long ADMIN_USER_ID = 1L;
    private static final String JDBC_URL =
        "jdbc:postgresql://localhost:5432/custom_report?password=should-not-be-audited";
    private static final String DB_USERNAME = "sensitive-db-user";
    private static final String DB_PASSWORD = "sensitive-db-password";

    @Autowired
    private CryptoUtil cryptoUtil;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private RequestMappingHandlerMapping requestMappingHandlerMapping;

    @Test
    void managementEndpointsRejectAnonymousAndOrdinaryUsers() throws Exception {
        Long datasourceId = createDatasource("cr-p0-04-management-ds");
        Authentication ordinary = authenticationFor(
            ORDINARY_USER_ID, "ordinary-super-admin-test", List.of("USER"));

        for (ManagementRequest request : managementRequests(datasourceId)) {
            mockMvc.perform(request.requestBuilder())
                .andExpect(status().isUnauthorized());
            mockMvc.perform(request.requestBuilder().with(authentication(ordinary)))
                .andExpect(status().isForbidden());
        }
    }

    @Test
    void publicHealthProbesExposeStatusWithoutDetails() throws Exception {
        for (String endpoint : List.of(
            "/actuator/health",
            "/actuator/health/readiness",
            "/actuator/health/liveness"
        )) {
            MvcResult result = mockMvc.perform(get(endpoint))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.components").doesNotExist())
                .andExpect(jsonPath("$.details").doesNotExist())
                .andReturn();

            String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
            assertFalse(body.contains("jdbc"));
            assertFalse(body.contains("PostgreSQL"));
        }
    }

    @Test
    void superAdminCanAccessManagementEndpoints() throws Exception {
        Long datasourceId = createDatasource("cr-p0-04-admin-ds");
        Authentication admin = authenticationFor(
            ADMIN_USER_ID, "admin", List.of("SUPER_ADMIN"));

        List<ManagementRequest> readable = List.of(
            new ManagementRequest("datasource list", get("/api/datasources")),
            new ManagementRequest("audit log list", get("/api/audit-logs")),
            new ManagementRequest("execution log list", get("/api/execution-logs")),
            new ManagementRequest("cache stats", get("/api/cache/stats")),
            new ManagementRequest("encryption status", get("/api/admin/encryption/status")),
            new ManagementRequest("integration app list", get("/api/integration-apps")),
            new ManagementRequest("dict type list", get("/api/dict/types")),
            new ManagementRequest("dynamic dict list", get("/api/dynamic-dicts")),
            new ManagementRequest("lineage tables", get("/api/lineage/tables")),
            new ManagementRequest("schedule list", get("/api/schedules")),
            new ManagementRequest(
                "schedule log list", get("/api/schedule-logs").param("scheduleId", "1")),
            new ManagementRequest("ai resource list", get("/api/ai/resources")
                .param("scene", "GENERAL")),
            new ManagementRequest("ai config", get("/api/ai/config")),
            new ManagementRequest("admin user list", get("/api/admin/users")),
            new ManagementRequest("admin user detail", get("/api/admin/users/1")),
            new ManagementRequest("admin role list", get("/api/admin/roles")),
            new ManagementRequest("admin role options", get("/api/admin/roles/options")),
            new ManagementRequest("admin role detail", get("/api/admin/roles/1")),
            new ManagementRequest("admin department tree", get("/api/admin/departments/tree")),
            new ManagementRequest("admin department detail", get("/api/admin/departments/1")),
            new ManagementRequest("identity provider list", get("/api/admin/identity/providers"))
        );

        for (ManagementRequest request : readable) {
            mockMvc.perform(request.requestBuilder().with(authentication(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
        }

        mockMvc.perform(post("/api/datasources/{id}/metadata/cache/clear", datasourceId)
                .with(authentication(admin)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(0));
        mockMvc.perform(post("/api/license/reload")
                .with(authentication(admin)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(0));
        mockMvc.perform(get("/api/admin/encryption/status")
                .with(authentication(admin)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(0))
            .andExpect(jsonPath("$.data.activeKeyId").value(cryptoUtil.activeKeyId()));
    }

    @Test
    void runtimeReadEndpointsRemainAvailableWithoutLeakingConnectionDetails() throws Exception {
        Long datasourceId = createDatasource("cr-p0-04-runtime-catalog");
        String dynamicCode = "cr_p0_04_runtime_" + UUID.randomUUID().toString().replace("-", "");
        jdbcTemplate.update("""
                INSERT INTO dynamic_dict
                    (code, name, source_type, manual_options, cache_seconds, status)
                VALUES (?, ?, 'manual', ?::jsonb, 300, 1)
                """,
            dynamicCode,
            "CR-P0-04 runtime dictionary",
            "[{\"value\":\"1\",\"label\":\"Option 1\"},{\"value\":\"2\",\"label\":\"Option 2\"}]"
        );
        Authentication ordinary = authenticationFor(
            ORDINARY_USER_ID, "runtime-reader", List.of("USER"));

        MvcResult catalogResult = mockMvc.perform(get("/api/datasources/all")
                .with(authentication(ordinary)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(0))
            .andReturn();

        String catalogBody = catalogResult.getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode options = objectMapper.readTree(catalogBody).path("data");
        JsonNode created = null;
        for (JsonNode option : options) {
            if (option.path("id").asLong() == datasourceId) {
                created = option;
                break;
            }
        }
        assertTrue(created != null, "数据源目录应包含新建数据源");
        assertEquals("cr-p0-04-runtime-catalog", created.path("name").asText());
        assertFalse(created.has("jdbcUrl"));
        assertFalse(created.has("username"));
        assertFalse(created.has("passwordEnc"));
        assertFalse(catalogBody.contains(JDBC_URL));
        assertFalse(catalogBody.contains(DB_USERNAME));
        assertFalse(catalogBody.contains(DB_PASSWORD));

        mockMvc.perform(get("/api/dict/active")
                .param("typeCode", "cr_p0_04_missing_type")
                .with(authentication(ordinary)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(0));

        mockMvc.perform(get("/api/dynamic-dicts/by-code/{code}", dynamicCode))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.code").value(dynamicCode))
            .andExpect(jsonPath("$.data.sourceType").doesNotExist())
            .andExpect(jsonPath("$.data.sqlTemplate").doesNotExist())
            .andExpect(jsonPath("$.data.datasourceId").doesNotExist())
            .andExpect(jsonPath("$.data.apiUrl").doesNotExist())
            .andExpect(jsonPath("$.data.labelApiUrl").doesNotExist())
            .andExpect(jsonPath("$.data.manualOptions").doesNotExist());
        mockMvc.perform(get("/api/dynamic-dicts/{code}/options", dynamicCode))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].value").value("1"));
        mockMvc.perform(get("/api/dynamic-dicts/{code}/children", dynamicCode))
            .andExpect(status().isOk());
        mockMvc.perform(get("/api/dynamic-dicts/{code}/label", dynamicCode)
                .param("value", "1"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(0));
    }

    @Test
    void successfulManagementOperationIsAuditedSynchronouslyWithoutSecrets() throws Exception {
        Authentication admin = authenticationFor(
            ADMIN_USER_ID, "admin", List.of("SUPER_ADMIN"));
        String name = "cr-p0-04-audit-" + UUID.randomUUID();
        String requestBody = objectMapper.writeValueAsString(Map.of(
            "name", name,
            "dbType", "postgresql",
            "jdbcUrl", JDBC_URL,
            "username", DB_USERNAME,
            "password", DB_PASSWORD,
            "driverClass", "org.postgresql.Driver",
            "maxPoolSize", 2,
            "status", 1
        ));

        MvcResult result = mockMvc.perform(post("/api/datasources")
                .with(authentication(admin))
                .header("User-Agent", "cr-p0-04-test-agent")
                .contentType(MediaType.APPLICATION_JSON)
                .content(requestBody))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(0))
            .andReturn();
        Long datasourceId = objectMapper.readTree(
            result.getResponse().getContentAsString(StandardCharsets.UTF_8)).path("data").asLong();

        // 不轮询、不等待异步线程：响应返回时同步成功审计必须已经可查询。
        Map<String, Object> audit = jdbcTemplate.queryForMap(
            "SELECT user_id, username, status, request_payload::text AS payload, error_message " +
                "FROM audit_log WHERE action = 'DATASOURCE_CREATE' AND resource_id = ? " +
                "ORDER BY id DESC LIMIT 1",
            datasourceId
        );
        assertEquals(ADMIN_USER_ID, ((Number) audit.get("user_id")).longValue());
        assertEquals("admin", audit.get("username"));
        assertEquals(1, ((Number) audit.get("status")).intValue());
        assertNull(audit.get("error_message"));
        String payload = String.valueOf(audit.get("payload"));
        assertTrue(payload.contains(name));
        assertFalse(payload.contains(JDBC_URL));
        assertFalse(payload.contains(DB_USERNAME));
        assertFalse(payload.contains(DB_PASSWORD));
    }

    @Test
    void managementControllerMappingsAreExplicitlyProtectedOrWhitelisted() {
        Set<String> managementPrefixes = Set.of(
            "/api/datasources",
            "/api/audit-logs",
            "/api/execution-logs",
            "/api/integration-apps",
            "/api/cache",
            "/api/dict",
            "/api/dynamic-dicts",
            "/api/lineage",
            "/api/schedules",
            "/api/schedule-logs",
            "/api/ai",
            "/api/admin"
        );
        Set<String> runtimeWhitelist = Set.of(
            "GET /api/datasources/all",
            "GET /api/dict/active",
            "GET /api/dynamic-dicts/by-code/{code}",
            "GET /api/dynamic-dicts/{code}/options",
            "GET /api/dynamic-dicts/{code}/children",
            "GET /api/dynamic-dicts/{code}/label"
        );

        List<String> violations = new ArrayList<>();
        for (Map.Entry<RequestMappingInfo, HandlerMethod> entry
                : requestMappingHandlerMapping.getHandlerMethods().entrySet()) {
            HandlerMethod handler = entry.getValue();
            for (String path : mappingPaths(entry.getKey())) {
                boolean management = managementPrefixes.stream().anyMatch(path::startsWith);
                if (!management || runtimeWhitelist.contains("GET " + path)) {
                    continue;
                }
                if (!hasSuperAdminPolicy(handler)) {
                    violations.add(handler.getBeanType().getSimpleName() + "#"
                        + handler.getMethod().getName() + " -> " + path);
                }
            }
        }

        assertTrue(violations.isEmpty(),
            "管理端映射必须显式要求 SUPER_ADMIN，运行时豁免必须登记: " + violations);
    }

    private List<ManagementRequest> managementRequests(Long datasourceId) {
        return List.of(
            new ManagementRequest("datasource list", get("/api/datasources")),
            new ManagementRequest("datasource detail", get("/api/datasources/{id}", datasourceId)),
            new ManagementRequest("audit log list", get("/api/audit-logs")),
            new ManagementRequest("execution log list", get("/api/execution-logs")),
            new ManagementRequest("cache stats", get("/api/cache/stats")),
            new ManagementRequest("cache keys", get("/api/cache/keys")),
            new ManagementRequest("encryption status", get("/api/admin/encryption/status")),
            new ManagementRequest("encryption rotate", post("/api/admin/encryption/rotate")),
            new ManagementRequest("integration app list", get("/api/integration-apps")),
            new ManagementRequest("license reload", post("/api/license/reload")),
            new ManagementRequest(
                "metadata cache clear",
                post("/api/datasources/{id}/metadata/cache/clear", datasourceId)),
            new ManagementRequest("dict type list", get("/api/dict/types")),
            new ManagementRequest("dict item list", get("/api/dict/items").param("typeCode", "x")),
            new ManagementRequest("dynamic dict list", get("/api/dynamic-dicts")),
            new ManagementRequest("dynamic dict detail", get("/api/dynamic-dicts/{id}", 1L)),
            new ManagementRequest("lineage tables", get("/api/lineage/tables")),
            new ManagementRequest(
                "lineage impact", get("/api/lineage/impact").param("tableName", "x")),
            new ManagementRequest("schedule list", get("/api/schedules")),
            new ManagementRequest("schedule detail", get("/api/schedules/{id}", 1L)),
            new ManagementRequest(
                "schedule log list", get("/api/schedule-logs").param("scheduleId", "1")),
            new ManagementRequest("ai resource list", get("/api/ai/resources")
                .param("scene", "GENERAL")),
            new ManagementRequest("ai config", get("/api/ai/config")),
            new ManagementRequest("ai ask", post("/api/ai/ask")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"question\":\"test\"}")),
            new ManagementRequest("admin user create", post("/api/admin/users")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "username": "security-probe-user",
                      "realName": "Security Probe",
                      "deptId": 1,
                      "status": 1,
                      "roleIds": []
                    }
                    """)),
            new ManagementRequest("admin user update", put("/api/admin/users/1")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "realName": "Security Probe",
                      "deptId": 1
                    }
                    """)),
            new ManagementRequest("admin user status", put("/api/admin/users/1/status")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":1}")),
            new ManagementRequest("admin user roles", put("/api/admin/users/1/roles")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"roleIds\":[]}")),
            new ManagementRequest("admin user password reset",
                post("/api/admin/users/1/password-reset")),
            new ManagementRequest("admin role create", post("/api/admin/roles")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "code": "SECURITY_PROBE",
                      "name": "Security Probe"
                    }
                    """)),
            new ManagementRequest("admin role update", put("/api/admin/roles/1")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "code": "SUPER_ADMIN",
                      "name": "Super Admin"
                    }
                    """)),
            new ManagementRequest("admin department create", post("/api/admin/departments")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "parentId": 0,
                      "name": "Security Probe"
                    }
                    """)),
            new ManagementRequest("identity provider create",
                post("/api/admin/identity/providers")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                        {
                          "providerCode": "security-probe",
                          "displayName": "Security Probe",
                          "issuer": "https://idp.example.test",
                          "discoveryUrl": "https://idp.example.test/.well-known/openid-configuration",
                          "clientId": "security-probe",
                          "clientSecret": "security-probe-secret",
                          "redirectUri": "https://reports.example.test/api/auth/sso/callback",
                          "enabled": true
                        }
                        """)),
            new ManagementRequest("identity provider update",
                put("/api/admin/identity/providers/1")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                        {
                          "providerCode": "security-probe",
                          "displayName": "Security Probe",
                          "issuer": "https://idp.example.test",
                          "discoveryUrl": "https://idp.example.test/.well-known/openid-configuration",
                          "clientId": "security-probe",
                          "redirectUri": "https://reports.example.test/api/auth/sso/callback",
                          "version": 0
                        }
                        """)),
            new ManagementRequest("identity provider status",
                put("/api/admin/identity/providers/1/status")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"enabled\":false,\"version\":0}")),
            new ManagementRequest("identity provider test",
                post("/api/admin/identity/providers/1/test")),
            new ManagementRequest("identity provider delete",
                delete("/api/admin/identity/providers/1")),
            new ManagementRequest("identity role mapping create",
                post("/api/admin/identity/providers/1/role-mappings")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"idpGroup\":\"security-probe\",\"roleId\":1}")),
            new ManagementRequest("identity role mapping update",
                put("/api/admin/identity/providers/1/role-mappings/1")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"idpGroup\":\"security-probe\",\"roleId\":1}")),
            new ManagementRequest("identity role mapping delete",
                delete("/api/admin/identity/providers/1/role-mappings/1")),
            new ManagementRequest("identity SCIM token create",
                post("/api/admin/identity/providers/1/scim-tokens")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"name\":\"security-probe\",\"expiresInDays\":1}")),
            new ManagementRequest("identity SCIM token revoke",
                delete("/api/admin/identity/providers/1/scim-tokens/1"))
        );
    }

    private boolean hasSuperAdminPolicy(HandlerMethod handler) {
        return hasSuperAdminPolicy(handler.getMethod().getAnnotation(
                org.springframework.security.access.prepost.PreAuthorize.class))
            || hasSuperAdminPolicy(handler.getBeanType().getAnnotation(
                org.springframework.security.access.prepost.PreAuthorize.class));
    }

    private boolean hasSuperAdminPolicy(
            org.springframework.security.access.prepost.PreAuthorize annotation) {
        return annotation != null && List.of(annotation.value()).contains("hasRole('SUPER_ADMIN')");
    }

    private Set<String> mappingPaths(RequestMappingInfo info) {
        if (info.getPathPatternsCondition() != null) {
            return info.getPathPatternsCondition().getPatternValues();
        }
        return info.getPatternValues();
    }

    private Authentication authenticationFor(Long userId, String username, List<String> roles) {
        LoginUser user = new LoginUser();
        user.setUserId(userId);
        user.setUsername(username);
        user.setRoles(roles);
        user.setEnabled(true);
        return new UsernamePasswordAuthenticationToken(user, null, user.getAuthorities());
    }

    private Long createDatasource(String name) {
        String encryptedPassword = cryptoUtil.encrypt(DB_PASSWORD);
        jdbcTemplate.update("""
                INSERT INTO datasource
                    (name, db_type, jdbc_url, username, password_enc, driver_class,
                     max_pool_size, status)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """,
            name,
            "postgresql",
            JDBC_URL,
            DB_USERNAME,
            encryptedPassword,
            "org.postgresql.Driver",
            2,
            1
        );
        return jdbcTemplate.queryForObject("SELECT LASTVAL()", Long.class);
    }

    private record ManagementRequest(
        String name,
        org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder requestBuilder
    ) {
        @Override
        public String toString() {
            return name;
        }
    }
}
