/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.integration;

import com.customreport.common.BizException;
import com.customreport.common.TenantContext;
import com.customreport.common.contract.ResourceCreationQuota;
import com.customreport.config.TenantDeploymentProperties;
import com.customreport.module.community.CommunityResourceCreationQuota;
import com.customreport.module.dashboard.dto.DashboardSaveRequest;
import com.customreport.module.dashboard.service.DashboardService;
import com.customreport.module.datasource.DatasourceService;
import com.customreport.module.datasource.dto.DatasourceRequest;
import com.customreport.module.license.LicensePayload;
import com.customreport.module.license.LicenseQuotaService;
import com.customreport.module.license.LicenseService;
import com.customreport.module.report.ReportService;
import com.customreport.module.report.dto.ReportRequest;
import com.customreport.common.tenant.EnabledTenantLookup;
import com.customreport.module.user.dto.UserCreateRequest;
import com.customreport.module.user.service.UserAdminService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doReturn;

@TestPropertySource(properties = "app.tenant.mode=SINGLE")
@Import(CommunityResourceCreationIntegrationTest.QuotaWiring.class)
class CommunityResourceCreationIntegrationTest extends AbstractIntegrationTest {
    private static final long TENANT_ID = 37L;

    @Autowired private DatasourceService datasources;
    @Autowired private UserAdminService users;
    @Autowired private ReportService reports;
    @Autowired private DashboardService dashboards;
    @Autowired private PlatformTransactionManager transactionManager;
    @MockitoSpyBean private LicenseService license;

    @TestConfiguration(proxyBeanMethods = false)
    static class QuotaWiring {
        @Bean
        @Primary
        ResourceCreationQuota communityQuotaForIntegrationTest(TenantDeploymentProperties deployment,
                EnabledTenantLookup tenants, LicenseQuotaService license) {
            return new CommunityResourceCreationQuota(deployment, tenants, license);
        }
    }

    @Test
    void createsAllFourResourcesWithoutPlatformPackageTables() {
        long departmentId = useNonPlatformDefaultTenantWithoutPackages();
        mockSuperAdminLogin();
        try (var ignored = TenantContext.open(TENANT_ID, "default")) {
            long userId = users.create(user("quota-new", departmentId)).getUserId();
            long datasourceId = datasources.create(datasource("quota-new"));
            var report = new ReportRequest();
            report.setCode("quota-new");
            report.setName("配额集成报表");
            report.setDatasourceId(datasourceId);
            report.setSqlTemplate("SELECT 1 AS value");
            long reportId = reports.create(report);
            var dashboard = new DashboardSaveRequest();
            dashboard.setCode("quota-new");
            dashboard.setName("配额集成看板");
            long dashboardId = dashboards.create(dashboard);

            assertThat(tenantOf("sys_user", userId)).isEqualTo(TENANT_ID);
            assertThat(tenantOf("datasource", datasourceId)).isEqualTo(TENANT_ID);
            assertThat(tenantOf("report_definition", reportId)).isEqualTo(TENANT_ID);
            assertThat(tenantOf("report_dashboard", dashboardId)).isEqualTo(TENANT_ID);
        }
    }

    @Test
    void rejectsUserAndDatasourceCreationAtDeploymentCapacityWithoutWriting() {
        long departmentId = useNonPlatformDefaultTenantWithoutPackages();
        var payload = new LicensePayload();
        payload.setMaxUsers(0);
        payload.setMaxDatasources(0);
        doReturn(payload).when(license).getQuotaPayload();

        try (var ignored = TenantContext.open(TENANT_ID, "default")) {
            assertThatThrownBy(() -> users.create(user("quota-denied", departmentId)))
                .isInstanceOfSatisfying(BizException.class, error -> assertThat(error.getCode()).isEqualTo(409));
            assertThatThrownBy(() -> datasources.create(datasource("quota-denied")))
                .isInstanceOfSatisfying(BizException.class, error -> assertThat(error.getCode()).isEqualTo(409));
        }
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM sys_user WHERE username = 'quota-denied'", Long.class)).isZero();
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM datasource WHERE name = 'quota-denied'", Long.class)).isZero();
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void concurrentUsersCompeteForTheLastDeploymentSeat() throws Exception {
        assertLastSlotIsNotOversold(true);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void concurrentDatasourcesCompeteForTheLastDeploymentSlot() throws Exception {
        assertLastSlotIsNotOversold(false);
    }

    private void assertLastSlotIsNotOversold(boolean creatingUsers) throws Exception {
        String table = creatingUsers ? "sys_user" : "datasource";
        String nameColumn = creatingUsers ? "username" : "name";
        String prefix = "quota-race-" + UUID.randomUUID() + "-";
        String originalCode = "quota-original-" + UUID.randomUUID();
        long originalTenantId = jdbcTemplate.queryForObject(
            "SELECT id FROM sys_tenant WHERE code = 'default'", Long.class);
        var transaction = new TransactionTemplate(transactionManager);
        // 不能提交原用例的 DROP TABLE：并发夹具只替换默认租户，套餐表保持原样且不给租户 37 配套餐。
        // NOT_SUPPORTED + 显式事务保证部门/租户先提交，工作线程可见；夹具写入失败时整体回滚。
        long departmentId = transaction.execute(status -> {
            jdbcTemplate.update("UPDATE sys_tenant SET code = ? WHERE id = ?", originalCode, originalTenantId);
            jdbcTemplate.update("INSERT INTO sys_tenant (id, code, name, status, lifecycle_status) VALUES (?, 'default', '社区并发测试租户', 1, 'ACTIVE')", TENANT_ID);
            return jdbcTemplate.queryForObject(
                "INSERT INTO sys_department (name, tenant_id) VALUES ('社区并发测试部门', ?) RETURNING id", Long.class, TENANT_ID);
        });
        try {
            long baseline = jdbcTemplate.queryForObject("SELECT count(*) FROM " + table, Long.class);
            var payload = new LicensePayload();
            payload.setMaxUsers(creatingUsers ? Math.toIntExact(baseline + 1) : -1);
            payload.setMaxDatasources(creatingUsers ? -1 : Math.toIntExact(baseline + 1));
            doReturn(payload).when(license).getQuotaPayload();

            var createdIds = createConcurrently(creatingUsers, prefix, departmentId);

            assertThat(createdIds).hasSize(1);
            assertThat(tenantOf(table, createdIds.get(0))).isEqualTo(TENANT_ID);
            assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM " + table, Long.class))
                .isEqualTo(baseline + 1);
            assertThat(jdbcTemplate.queryForObject(
                "SELECT count(*) FROM " + table + " WHERE " + nameColumn + " LIKE ?", Long.class, prefix + "%"))
                .isEqualTo(1L);
        } finally {
            // 工作线程已退出，再提交清理；同时恢复原默认租户，避免污染本类及后续完整版测试。
            transaction.executeWithoutResult(status -> {
                jdbcTemplate.update("DELETE FROM sys_identity_managed_role WHERE user_id IN (SELECT id FROM sys_user WHERE tenant_id = ? AND username LIKE ?)", TENANT_ID, prefix + "%");
                jdbcTemplate.update("DELETE FROM sys_user_role WHERE user_id IN (SELECT id FROM sys_user WHERE tenant_id = ? AND username LIKE ?)", TENANT_ID, prefix + "%");
                jdbcTemplate.update("DELETE FROM sys_user WHERE tenant_id = ? AND username LIKE ?", TENANT_ID, prefix + "%");
                jdbcTemplate.update("DELETE FROM datasource WHERE tenant_id = ? AND name LIKE ?", TENANT_ID, prefix + "%");
                jdbcTemplate.update("DELETE FROM sys_department WHERE id = ? AND tenant_id = ?", departmentId, TENANT_ID);
                jdbcTemplate.update("DELETE FROM sys_tenant WHERE id = ? AND code = 'default'", TENANT_ID);
                jdbcTemplate.update("UPDATE sys_tenant SET code = 'default' WHERE id = ? AND code = ?", originalTenantId, originalCode);
            });
        }
    }

    private List<Long> createConcurrently(boolean creatingUsers, String prefix, long departmentId) throws Exception {
        // 复用已有用户/数据源配额回归的线程池 + 起跑闩锁模式，额外等待全部线程就绪。
        int attempts = 4;
        var pool = Executors.newFixedThreadPool(attempts);
        var ready = new CountDownLatch(attempts);
        var start = new CountDownLatch(1);
        List<Future<Long>> futures = new ArrayList<>();
        try {
            for (int i = 0; i < attempts; i++) {
                String name = prefix + i;
                futures.add(pool.submit(() -> {
                    try (var ignored = TenantContext.open(TENANT_ID, "default")) {
                        mockSuperAdminLogin();
                        ready.countDown();
                        assertThat(start.await(10, TimeUnit.SECONDS)).as("并发起跑信号").isTrue();
                        try {
                            return creatingUsers ? users.create(user(name, departmentId)).getUserId()
                                : datasources.create(datasource(name));
                        } catch (BizException error) {
                            // 只接受容量不足：用户名冲突、租户准入失败和其他异常都必须使测试失败。
                            assertThat(error.getCode()).isEqualTo(409);
                            assertThat(error.getMessage()).contains("商业授权上限");
                            return null;
                        }
                    } finally {
                        SecurityContextHolder.clearContext();
                    }
                }));
            }
            assertThat(ready.await(10, TimeUnit.SECONDS)).as("全部并发线程已就绪").isTrue();
            start.countDown();
            List<Long> createdIds = new ArrayList<>();
            int rejected = 0;
            for (Future<Long> future : futures) {
                Long id = future.get(20, TimeUnit.SECONDS);
                if (id == null) rejected++;
                else createdIds.add(id);
            }
            assertThat(rejected).isEqualTo(attempts - 1);
            return createdIds;
        } finally {
            start.countDown();
            pool.shutdownNow();
            assertThat(pool.awaitTermination(20, TimeUnit.SECONDS)).as("并发线程在夹具清理前退出").isTrue();
        }
    }

    private long useNonPlatformDefaultTenantWithoutPackages() {
        // 本类使用 PostgreSQL 事务回滚恢复这些 DDL 和夹具，避免影响完整版回归。
        jdbcTemplate.execute("DROP TABLE sys_tenant_subscription, sys_tenant_quota, sys_tenant_plan_feature, sys_tenant_plan_quota, sys_tenant_plan");
        jdbcTemplate.update("UPDATE sys_tenant SET code = 'quota-original-default' WHERE code = 'default'");
        jdbcTemplate.update("INSERT INTO sys_tenant (id, code, name, status, lifecycle_status) VALUES (?, 'default', '社区测试租户', 1, 'ACTIVE')", TENANT_ID);
        return jdbcTemplate.queryForObject("INSERT INTO sys_department (name, tenant_id) VALUES ('社区测试部门', ?) RETURNING id", Long.class, TENANT_ID);
    }

    private Long tenantOf(String table, long id) {
        return jdbcTemplate.queryForObject("SELECT tenant_id FROM " + table + " WHERE id = ?", Long.class, id);
    }

    private UserCreateRequest user(String name, long departmentId) {
        var request = new UserCreateRequest();
        request.setUsername(name);
        request.setRealName(name);
        request.setDeptId(departmentId);
        request.setStatus(1);
        return request;
    }

    private DatasourceRequest datasource(String name) {
        var request = new DatasourceRequest();
        request.setName(name);
        request.setDbType("postgresql");
        request.setJdbcUrl(testDatasourceUrl);
        request.setUsername(testDatasourceUsername);
        request.setPassword(testDatasourcePassword);
        request.setStatus(1);
        return request;
    }
}
