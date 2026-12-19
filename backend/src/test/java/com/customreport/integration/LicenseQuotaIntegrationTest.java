/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.integration;

import com.customreport.common.BizException;
import com.customreport.common.TenantContext;
import com.customreport.module.datasource.DatasourceService;
import com.customreport.module.datasource.dto.DatasourceRequest;
import com.customreport.module.license.LicensePayload;
import com.customreport.module.license.LicenseQuotaService;
import com.customreport.module.license.LicenseService;
import com.customreport.module.license.LicenseStatus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doReturn;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DisplayName("商业授权配额集成")
@Transactional(propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
class LicenseQuotaIntegrationTest extends AbstractIntegrationTest {

    private static final String PREFIX = "cr-p1-05-";

    @Autowired private DatasourceService datasourceService;
    @Autowired private LicenseQuotaService quotaService;
    @SpyBean private LicenseService licenseService;

    private long baselineDatasources;

    @BeforeEach
    void cleanBefore() {
        cleanTestData();
        baselineDatasources = quotaService.usage().datasourcesUsed();
    }

    @AfterEach
    void cleanAfter() {
        cleanTestData();
    }

    @Test
    @DisplayName("未达上限时创建成功，使用量随新增数据源增长")
    void shouldCreateDatasourceBelowLimit() {
        license(10);

        Long id = datasourceService.create(request(requestName("below-limit")));

        assertThat(id).isNotNull();
        assertThat(quotaService.usage().datasourcesUsed()).isEqualTo(baselineDatasources + 1);
    }

    @Test
    @DisplayName("达到边界后以 409 拒绝，失败后无脏数据")
    void shouldRejectAtLimitWithoutDirtyData() {
        license((int) baselineDatasources);
        String name = requestName("at-limit");

        assertThatThrownBy(() -> datasourceService.create(request(name)))
            .isInstanceOf(BizException.class)
            .satisfies(e -> assertThat(((BizException) e).getCode()).isEqualTo(409));
        assertThat(count(name)).isZero();
    }

    @Test
    @DisplayName("-1 表示不限，可继续创建")
    void shouldAllowUnlimitedDatasources() {
        license(-1);

        Long id = datasourceService.create(request(requestName("unlimited")));

        assertThat(id).isNotNull();
    }

    @Test
    @DisplayName("状态接口展示已用和上限")
    void shouldExposeUsageInStatus() throws Exception {
        license(10);
        LicenseStatus status = new LicenseStatus();
        status.setValid(true);
        status.setMaxUsers(-1);
        status.setMaxDatasources(10);
        doReturn(status).when(licenseService).status();

        mockMvc.perform(get("/api/license/status"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(0))
            .andExpect(jsonPath("$.data.valid").value(true))
            .andExpect(jsonPath("$.data.maxUsers").value(-1))
            .andExpect(jsonPath("$.data.maxDatasources").value(10))
            .andExpect(jsonPath("$.data.usersUsed").isNumber())
            .andExpect(jsonPath("$.data.datasourcesUsed").value(baselineDatasources));
    }

    @Test
    @DisplayName("HTTP 边界返回 409 并保留错误码")
    void shouldReturnHttp409AtLimit() throws Exception {
        license((int) baselineDatasources);
        String name = requestName("http-409");

        mockMvc.perform(post("/api/datasources")
                .with(authentication(superAdmin()))
                .contentType("application/json")
                .content(json(request(name))))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value(409))
            .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("商业授权上限")));
        assertThat(count(name)).isZero();
        assertThat(jdbcTemplate.queryForObject(
            "SELECT count(*) FROM audit_log " +
                "WHERE action = 'DATASOURCE_CREATE' AND resource_name = ? " +
                "AND status = 0 AND error_message = '业务异常[code=409]'",
            Long.class, name)).isEqualTo(1L);
    }

    @Test
    @DisplayName("并发创建不会超过剩余配额")
    void shouldNotOversellUnderConcurrency() throws Exception {
        license((int) baselineDatasources + 1);
        int attempts = 4;
        ExecutorService pool = Executors.newFixedThreadPool(attempts);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> futures = new ArrayList<>();
        TenantContext.TenantScope tenant = TenantContext.capture();
        try {
            for (int i = 0; i < attempts; i++) {
                String name = requestName("concurrent-" + i);
                futures.add(pool.submit((Callable<Boolean>) () -> {
                    start.await(5, TimeUnit.SECONDS);
                    return TenantContext.callWith(tenant, () -> {
                        try {
                            datasourceService.create(request(name));
                            return true;
                        } catch (RuntimeException e) {
                            return false;
                        }
                    });
                }));
            }
            start.countDown();
            long succeeded = futures.stream().filter(this::success).count();

            assertThat(succeeded).isEqualTo(1);
            assertThat(quotaService.usage().datasourcesUsed())
                .isEqualTo(baselineDatasources + 1);
        } finally {
            pool.shutdownNow();
        }
    }

    private boolean success(Future<Boolean> future) {
        try {
            return future.get(10, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    private LicensePayload license(int maxDatasources) {
        LicensePayload payload = new LicensePayload();
        payload.setMaxDatasources(maxDatasources);
        payload.setMaxUsers(-1);
        doReturn(payload).when(licenseService).getQuotaPayload();
        doReturn(true).when(licenseService).isValid();
        return payload;
    }

    private DatasourceRequest request(String name) {
        DatasourceRequest request = new DatasourceRequest();
        request.setName(name);
        request.setDbType("postgresql");
        request.setJdbcUrl("jdbc:postgresql://127.0.0.1:5432/custom_report");
        request.setUsername("test");
        request.setPassword("test");
        request.setStatus(1);
        return request;
    }

    private String requestName(String suffix) {
        return PREFIX + suffix + "-" + System.nanoTime();
    }

    private long count(String name) {
        return jdbcTemplate.queryForObject(
            "SELECT count(*) FROM datasource WHERE name = ?", Long.class, name);
    }

    private org.springframework.security.core.Authentication superAdmin() {
        com.customreport.security.LoginUser user = new com.customreport.security.LoginUser();
        user.setUserId(1L);
        user.setUsername("admin");
        user.setRoles(List.of("SUPER_ADMIN"));
        user.setEnabled(true);
        return new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
            user, null, user.getAuthorities());
    }

    private String json(DatasourceRequest request) throws Exception {
        return new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(request);
    }

    private void cleanTestData() {
        jdbcTemplate.update("DELETE FROM datasource WHERE name LIKE ?", PREFIX + "%");
    }
}
