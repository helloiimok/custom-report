/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.integration;

import com.customreport.common.TenantContext;
import com.customreport.common.CryptoUtil;
import com.customreport.config.RateLimitFilter;
import com.customreport.module.datasource.entity.Datasource;
import com.customreport.security.LoginUser;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * 集成测试基类 — 所有集成测试应继承此类
 *
 * <p>约定：
 * <ul>
 *   <li>使用 {@code application-test.yml} 配置（PostgreSQL 直连或 Testcontainers）</li>
 *   <li>每个测试方法的事务自动回滚（{@link Transactional}）</li>
 *   <li>提供 {@link #mockLogin} / {@link #mockSuperAdminLogin} 快速设置安全上下文</li>
 *   <li>统一重置序列：{@link #resetSequences} 确保主键自增不冲突</li>
 * </ul>
 *
 * <p>本地运行要求：PostgreSQL 实例运行在 {@code localhost:5432}（有 Docker 时可用 Testcontainers 自动启动）。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
public abstract class AbstractIntegrationTest {

    @Autowired
    protected JdbcTemplate jdbcTemplate;

    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    protected CryptoUtil cryptoUtil;

    @Autowired
    protected RateLimitFilter rateLimitFilter;

    @Value("${spring.datasource.url}")
    protected String testDatasourceUrl;

    @Value("${spring.datasource.username}")
    protected String testDatasourceUsername;

    @Value("${spring.datasource.password}")
    protected String testDatasourcePassword;

    @Value("${spring.datasource.driver-class-name}")
    protected String testDatasourceDriverClass;

    @BeforeAll
    static void resetSequences(@Autowired JdbcTemplate jt) {
        jt.execute("SELECT setval('report_category_id_seq', (SELECT COALESCE(MAX(id), 1) FROM report_category), true)");
        jt.execute("SELECT setval('report_definition_id_seq', (SELECT COALESCE(MAX(id), 1) FROM report_definition), true)");
        jt.execute("SELECT setval('datasource_id_seq', (SELECT COALESCE(MAX(id), 1) FROM datasource), true)");
        jt.execute("SELECT setval('sys_user_id_seq', (SELECT COALESCE(MAX(id), 1) FROM sys_user), true)");
        jt.execute("SELECT setval('sys_department_id_seq', (SELECT COALESCE(MAX(id), 1) FROM sys_department), true)");
        jt.execute("SELECT setval('sys_role_id_seq', (SELECT COALESCE(MAX(id), 1) FROM sys_role), true)");
        jt.execute("SELECT setval('seq_sys_tenant', (SELECT COALESCE(MAX(id), 1) FROM sys_tenant), true)");
        jt.execute("SELECT setval(pg_get_serial_sequence('sys_tenant_plan', 'id'), (SELECT COALESCE(MAX(id), 1) FROM sys_tenant_plan), true)");
        jt.execute("SELECT setval(pg_get_serial_sequence('sys_tenant_plan_feature', 'id'), (SELECT COALESCE(MAX(id), 1) FROM sys_tenant_plan_feature), true)");
        jt.execute("SELECT setval(pg_get_serial_sequence('sys_tenant_plan_quota', 'id'), (SELECT COALESCE(MAX(id), 1) FROM sys_tenant_plan_quota), true)");
        jt.execute("SELECT setval(pg_get_serial_sequence('sys_tenant_subscription', 'id'), (SELECT COALESCE(MAX(id), 1) FROM sys_tenant_subscription), true)");
        jt.execute("SELECT setval(pg_get_serial_sequence('sys_tenant_quota', 'id'), (SELECT COALESCE(MAX(id), 1) FROM sys_tenant_quota), true)");
        jt.execute("SELECT setval(pg_get_serial_sequence('sys_tenant_ledger', 'id'), (SELECT COALESCE(MAX(id), 1) FROM sys_tenant_ledger), true)");
        jt.execute("SELECT setval(pg_get_serial_sequence('sys_tenant_operation_log', 'id'), (SELECT COALESCE(MAX(id), 1) FROM sys_tenant_operation_log), true)");
        jt.execute("SELECT setval(pg_get_serial_sequence('sys_identity_provider', 'id'), (SELECT COALESCE(MAX(id), 1) FROM sys_identity_provider), true)");
        jt.execute("SELECT setval(pg_get_serial_sequence('sys_identity_binding', 'id'), (SELECT COALESCE(MAX(id), 1) FROM sys_identity_binding), true)");
        jt.execute("SELECT setval(pg_get_serial_sequence('sys_identity_role_mapping', 'id'), (SELECT COALESCE(MAX(id), 1) FROM sys_identity_role_mapping), true)");
        jt.execute("SELECT setval(pg_get_serial_sequence('sys_identity_login_state', 'id'), (SELECT COALESCE(MAX(id), 1) FROM sys_identity_login_state), true)");
        jt.execute("SELECT setval(pg_get_serial_sequence('sys_identity_group', 'id'), (SELECT COALESCE(MAX(id), 1) FROM sys_identity_group), true)");
        jt.execute("SELECT setval(pg_get_serial_sequence('sys_scim_token', 'id'), (SELECT COALESCE(MAX(id), 1) FROM sys_scim_token), true)");
        jt.execute("SELECT setval(pg_get_serial_sequence('dc_template', 'id'), (SELECT COALESCE(MAX(id), 1) FROM dc_template), true)");
        jt.execute("SELECT setval(pg_get_serial_sequence('dc_template_version', 'id'), (SELECT COALESCE(MAX(id), 1) FROM dc_template_version), true)");
        jt.execute("SELECT setval(pg_get_serial_sequence('dc_field', 'id'), (SELECT COALESCE(MAX(id), 1) FROM dc_field), true)");
        jt.execute("SELECT setval(pg_get_serial_sequence('dc_field_option', 'id'), (SELECT COALESCE(MAX(id), 1) FROM dc_field_option), true)");
        jt.execute("SELECT setval(pg_get_serial_sequence('dc_validation_rule', 'id'), (SELECT COALESCE(MAX(id), 1) FROM dc_validation_rule), true)");
        jt.execute("SELECT setval(pg_get_serial_sequence('dc_form_layout', 'id'), (SELECT COALESCE(MAX(id), 1) FROM dc_form_layout), true)");
        jt.execute("SELECT setval(pg_get_serial_sequence('dc_operation_audit', 'id'), (SELECT COALESCE(MAX(id), 1) FROM dc_operation_audit), true)");
        jt.execute("SELECT setval(pg_get_serial_sequence('dc_publish_attempt', 'id'), (SELECT COALESCE(MAX(id), 1) FROM dc_publish_attempt), true)");
        jt.execute("SELECT setval(pg_get_serial_sequence('dc_table_registry', 'id'), (SELECT COALESCE(MAX(id), 1) FROM dc_table_registry), true)");
        jt.execute("SELECT setval(pg_get_serial_sequence('dc_metadata_revision', 'id'), (SELECT COALESCE(MAX(id), 1) FROM dc_metadata_revision), true)");
        jt.execute("SELECT setval(pg_get_serial_sequence('dc_task', 'id'), (SELECT COALESCE(MAX(id), 1) FROM dc_task), true)");
        jt.execute("SELECT setval(pg_get_serial_sequence('dc_approval_binding', 'id'), (SELECT COALESCE(MAX(id), 1) FROM dc_approval_binding), true)");
        jt.execute("SELECT setval(pg_get_serial_sequence('dc_submission', 'id'), (SELECT COALESCE(MAX(id), 1) FROM dc_submission), true)");
        jt.execute("SELECT setval(pg_get_serial_sequence('dc_submission_version', 'id'), (SELECT COALESCE(MAX(id), 1) FROM dc_submission_version), true)");
        jt.execute("SELECT setval(pg_get_serial_sequence('dc_submission_value', 'id'), (SELECT COALESCE(MAX(id), 1) FROM dc_submission_value), true)");
        jt.execute("SELECT setval(pg_get_serial_sequence('dc_submission_history', 'id'), (SELECT COALESCE(MAX(id), 1) FROM dc_submission_history), true)");
        jt.execute("SELECT setval(pg_get_serial_sequence('dc_submission_detail', 'id'), (SELECT COALESCE(MAX(id), 1) FROM dc_submission_detail), true)");
        jt.execute("SELECT setval(pg_get_serial_sequence('dc_submission_detail_value', 'id'), (SELECT COALESCE(MAX(id), 1) FROM dc_submission_detail_value), true)");
        // 数据资产发布会写入 report_dataset，开发库已有数据时序列可能落后
        jt.execute("SELECT setval(pg_get_serial_sequence('report_dataset', 'id'), (SELECT COALESCE(MAX(id), 1) FROM report_dataset), true)");
        jt.execute("SELECT setval(pg_get_serial_sequence('report_dataset_field', 'id'), (SELECT COALESCE(MAX(id), 1) FROM report_dataset_field), true)");
    }

    @BeforeEach
    void initializeTenantTestContext() {
        rateLimitFilter.resetCountersForTests();
        SecurityContextHolder.clearContext();
        TenantContext.set(TenantContext.DEFAULT_TENANT_ID, TenantContext.DEFAULT_TENANT_CODE);
    }

    @AfterEach
    void tearDownTenant() {
        TenantContext.clear();
        SecurityContextHolder.clearContext();
    }

    /**
     * 以指定用户身份登录（设置 SecurityContext）
     * <p>principal 为 {@link LoginUser} 对象，与业务代码中的 {@code currentUser()} 兼容。</p>
     */
    protected Authentication mockLogin(Long userId, String username, List<String> roles) {
        LoginUser loginUser = new LoginUser();
        loginUser.setUserId(userId);
        loginUser.setUsername(username);
        loginUser.setRoles(roles);
        Authentication auth = new UsernamePasswordAuthenticationToken(loginUser, null, loginUser.getAuthorities());
        SecurityContextHolder.getContext().setAuthentication(auth);
        return auth;
    }

    /**
     * 以 SUPER_ADMIN 身份登录
     */
    protected void mockSuperAdminLogin() {
        mockLogin(1L, "admin", List.of("SUPER_ADMIN"));
    }

    protected Authentication mockSuperAdminAuthentication() {
        return mockLogin(1L, "admin", List.of("SUPER_ADMIN"));
    }

    /**
     * 创建指向测试库的可执行数据源夹具，避免集成测试依赖固定端口或凭据。
     */
    protected Datasource executablePostgresDatasource(String name) {
        Datasource datasource = new Datasource();
        datasource.setName(name);
        datasource.setDbType("postgresql");
        datasource.setJdbcUrl(testDatasourceUrl);
        datasource.setUsername(testDatasourceUsername);
        datasource.setPasswordEnc(cryptoUtil.encrypt(testDatasourcePassword));
        datasource.setDriverClass(testDatasourceDriverClass);
        datasource.setMaxPoolSize(5);
        datasource.setStatus(1);
        datasource.setCreatedAt(LocalDateTime.now());
        datasource.setUpdatedAt(LocalDateTime.now());
        return datasource;
    }

    /**
     * 删除采集测试生成的物理表。
     *
     * <p>采集物理表名是 {@code dc_collect_<templateCode>_v<版本>}（前缀取自
     * {@code dc_collection_setting.table_prefix} 的默认值 {@code dc_collect_}），
     * 明细表再加 {@code _detail} 后缀。此前多个测试按 {@code dc_<code>_v001}
     * 拼接，表名短了 {@code collect_} 一段，DROP 全部落空，于是每次运行都在库里
     * 留下残留表，下一次运行又被发布流程以「已存在但未登记」拒绝。</p>
     */
    protected void dropCollectedTables(String templateCode, int... versions) {
        for (int version : versions) {
            String base = String.format("dc_collect_%s_v%03d", templateCode, version);
            jdbcTemplate.execute("DROP TABLE IF EXISTS " + base + " CASCADE");
            jdbcTemplate.execute("DROP TABLE IF EXISTS " + base + "_detail CASCADE");
        }
    }

    /**
     * 保证测试用的填报人/审批人账号存在。
     *
     * <p>采集相关用例把「填报人 2 / 审批人 3」当常量使用，但这两个账号不是 V2 种子数据，
     * 而是历史上某个用例顺手插进去的。于是这些用例只在「被别的用例污染过的库」上通过，
     * 单独在一个全新库上跑就会报「填报人不存在或已停用」——典型的用例间隐式依赖。
     * 用例自己在准备阶段显式声明依赖，库是不是全新就无所谓了。</p>
     */
    protected void ensureTestUser(long userId, String username) {
        jdbcTemplate.update(
            "INSERT INTO sys_user (id, username, password_hash, real_name, status, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, 1, NOW(), NOW()) ON CONFLICT (id) DO NOTHING",
            userId, username, "test-password-hash", username);
        jdbcTemplate.execute("SELECT setval('sys_user_id_seq', (SELECT MAX(id) FROM sys_user), true)");
    }

    /**
     * 把 admin 的口令复位为 IntegrationTest 基线口令，供依赖真实口令登录的用例使用。
     *
     * <p>本地开发库里 admin 的口令与「首次登录强制改密」标记会被人工改过，
     * 直接用种子口令断言登录成功会随环境漂移而失败。用例执行前调用本方法，
     * 登录断言就只依赖代码路径本身。<b>方法不提交事务</b>，由 {@code @Transactional} 回滚。</p>
     */
    protected void resetAdminPasswordForTest() {
        jdbcTemplate.update(
            "UPDATE sys_user SET password_hash = ?, password_change_required = FALSE WHERE username = 'admin'",
            ADMIN_BASELINE_PASSWORD_HASH);
    }

    /** 基线口令 {@code admin123} 的 BCrypt(strength=10) 摘要，与 V2 种子一致。 */
    private static final String ADMIN_BASELINE_PASSWORD_HASH =
        "$2a$10$DclU5uaikESlCBICUO2G1u16hkLjZvpQ0ue7I3fErOPZIpvyP/tXy";

    /** 与 {@link #ADMIN_BASELINE_PASSWORD_HASH} 对应的明文口令。 */
    protected static final String ADMIN_BASELINE_PASSWORD = "admin123";

    /**
     * 为自建业务租户补齐平台运营基线：一个有效专业版订阅和五类资源配额。
     */
    protected void ensureTenantOperationsFixture(long tenantId, String tenantCode) {
        Long planId = jdbcTemplate.queryForObject(
            "SELECT id FROM sys_tenant_plan WHERE code = 'PROFESSIONAL'", Long.class);
        assertNotNull(planId, "测试库必须包含 PROFESSIONAL 套餐");

        jdbcTemplate.update("""
                INSERT INTO sys_tenant_subscription
                    (tenant_id, plan_id, status, starts_at, created_at, updated_at)
                SELECT ?, ?, 'ACTIVE', NOW(), NOW(), NOW()
                WHERE NOT EXISTS (
                    SELECT 1 FROM sys_tenant_subscription
                    WHERE tenant_id = ? AND status = 'ACTIVE'
                )
                """, tenantId, planId, tenantId);
        jdbcTemplate.update("""
                INSERT INTO sys_tenant_quota
                    (tenant_id, quota_key, quota_limit, updated_at)
                SELECT ?, pq.quota_key, pq.quota_limit, NOW()
                FROM sys_tenant_plan_quota pq
                WHERE pq.plan_id = ?
                ON CONFLICT (tenant_id, quota_key) DO NOTHING
                """, tenantId, planId);
    }
}
