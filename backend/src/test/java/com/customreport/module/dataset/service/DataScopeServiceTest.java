/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.dataset.service;

import com.customreport.common.BizException;
import com.customreport.infra.exec.ExecutionResult;
import com.customreport.infra.exec.SqlExecutor;
import com.customreport.module.dataset.dto.DataScopeRuleRequest;
import com.customreport.module.dataset.dto.DataScopeRuleVO;
import com.customreport.module.dataset.entity.ReportDataScopeRule;
import com.customreport.module.dataset.entity.ReportDataset;
import com.customreport.module.dataset.mapper.ReportDataScopeRuleMapper;
import com.customreport.module.dataset.mapper.ReportDatasetMapper;
import com.customreport.module.user.entity.SysRole;
import com.customreport.module.user.entity.SysUser;
import com.customreport.module.user.entity.SysUserRole;
import com.customreport.module.user.mapper.SysRoleMapper;
import com.customreport.module.user.mapper.SysUserMapper;
import com.customreport.module.user.mapper.SysUserRoleMapper;
import com.customreport.security.LoginUser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("DataScopeService - 多角色行级数据权限")
class DataScopeServiceTest {

    private static final Long DATASET_ID = 100L;
    private static final Long USER_ID = 42L;

    @Mock private ReportDataScopeRuleMapper ruleMapper;
    @Mock private ReportDatasetMapper datasetMapper;
    @Mock private SysUserMapper sysUserMapper;
    @Mock private SysUserRoleMapper sysUserRoleMapper;
    @Mock private SysRoleMapper sysRoleMapper;
    @Mock private SqlExecutor sqlExecutor;

    private DataScopeService service;

    @BeforeEach
    void setUp() {
        service = new DataScopeService(ruleMapper, datasetMapper, sysUserMapper,
            sysUserRoleMapper, sysRoleMapper, sqlExecutor);
        mockLogin(USER_ID, List.of("STALE_JWT_ROLE"));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("数据库角色实时生效，不信任 JWT 中的旧角色")
    void resolvesRolesFromDatabaseInsteadOfJwt() {
        activeUserWithRoles(USER_ID, 10L, 20L);
        when(ruleMapper.selectByDatasetIdAndRoles(DATASET_ID, USER_ID)).thenReturn(List.of());

        ResolvedDataScope scope = service.resolve(DATASET_ID, USER_ID);

        assertThat(scope.explanation().effectiveRoles())
            .containsExactly("REPORT_ADMIN", "REPORT_USER")
            .doesNotContain("STALE_JWT_ROLE");
        verify(sysUserRoleMapper).selectByUserId(USER_ID);
    }

    @Test
    @DisplayName("单角色规则按角色组生成条件")
    void singleRoleRule() {
        activeUserWithRoles(USER_ID, 10L);
        ReportDataScopeRule roleRule = rule(1L, "region_code", "=", "#{userId}");
        roleRule.setRoleId(10L);
        when(ruleMapper.selectByDatasetIdAndRoles(DATASET_ID, USER_ID))
            .thenReturn(List.of(roleRule));
        when(sysRoleMapper.selectBatchIds(List.of(10L))).thenReturn(List.of(role("REPORT_ADMIN")));

        ResolvedDataScope scope = service.resolve(DATASET_ID, USER_ID);

        assertThat(scope.explanation().whereClause())
            .isEqualTo("(region_code = #{_scope_1})");
        assertThat(scope.params()).containsEntry("_scope_1", USER_ID);
        assertThat(scope.explanation().params()).isEqualTo(scope.params());
    }

    @Test
    @DisplayName("多角色组之间 OR，组内保留 AND/OR")
    void multipleRoleGroupsAreOred() {
        activeUserWithRoles(USER_ID, 10L, 20L);
        ReportDataScopeRule adminRule = rule(1L, "org_code", "=", "#{deptId}");
        adminRule.setRoleId(10L);
        ReportDataScopeRule userRule = rule(2L, "region_code", "=", "'3201'");
        userRule.setRoleId(20L);
        userRule.setLogicOp("OR");
        ReportDataScopeRule userRule2 = rule(3L, "status", "=", "'active'");
        userRule2.setRoleId(20L);
        userRule2.setLogicOp("OR");
        when(ruleMapper.selectByDatasetIdAndRoles(DATASET_ID, USER_ID))
            .thenReturn(List.of(adminRule, userRule, userRule2));
        when(sysRoleMapper.selectBatchIds(List.of(10L, 20L)))
            .thenReturn(List.of(role("REPORT_ADMIN"), role("REPORT_USER")));

        ResolvedDataScope scope = service.resolve(DATASET_ID, USER_ID);

        assertThat(scope.explanation().whereClause()).isEqualTo(
            "((org_code = #{_scope_1}) OR (region_code = #{_scope_2} OR status = #{_scope_3}))");
        assertThat(scope.explanation().groups()).hasSize(2);
        assertThat(scope.explanation().groups().get(1).rules().get(1).logicOp()).isEqualTo("OR");
    }

    @Test
    @DisplayName("全局规则 AND 角色组合条件")
    void globalRulesAndRoleGroups() {
        activeUserWithRoles(USER_ID, 10L);
        ReportDataScopeRule global = rule(1L, "tenant_id", "=", "1");
        ReportDataScopeRule roleRule = rule(2L, "owner_id", "=", "#{userId}");
        roleRule.setRoleId(10L);
        when(ruleMapper.selectByDatasetIdAndRoles(DATASET_ID, USER_ID))
            .thenReturn(List.of(global, roleRule));
        when(sysRoleMapper.selectBatchIds(List.of(10L))).thenReturn(List.of(role("REPORT_ADMIN")));

        ResolvedDataScope scope = service.resolve(DATASET_ID, USER_ID);

        assertThat(scope.explanation().whereClause())
            .isEqualTo("tenant_id = #{_scope_1} AND (owner_id = #{_scope_2})");
    }

    @Test
    @DisplayName("无普通角色时 fail-closed 为 1 = 0")
    void noOrdinaryRoleFailsClosed() {
        activeUserWithRoles(USER_ID);

        ResolvedDataScope scope = service.resolve(DATASET_ID, USER_ID);

        assertThat(scope.explanation().mode()).isEqualTo("DENY");
        assertThat(scope.explanation().whereClause()).isEqualTo("1 = 0");
        verify(ruleMapper, never()).selectByDatasetIdAndRoles(any(), any());
    }

    @Test
    @DisplayName("SUPER_ADMIN 与普通角色共存仍然 bypass")
    void superAdminWithOrdinaryRoleStillBypasses() {
        activeUserWithRoles(USER_ID, 1L, 10L);

        ResolvedDataScope scope = service.resolve(DATASET_ID, USER_ID);

        assertThat(scope.explanation().bypass()).isTrue();
        assertThat(scope.explanation().mode()).isEqualTo("BYPASS");
        assertThat(scope.explanation().whereClause()).isEmpty();
        verify(ruleMapper, never()).selectByDatasetIdAndRoles(any(), any());
    }

    @Test
    @DisplayName("重复角色绑定去重且保持顺序")
    void duplicateRoleBindingsAreDeduplicated() {
        activeUserWithRoles(USER_ID, 10L, 10L, 20L);
        when(ruleMapper.selectByDatasetIdAndRoles(DATASET_ID, USER_ID)).thenReturn(List.of());

        ResolvedDataScope scope = service.resolve(DATASET_ID, USER_ID);

        assertThat(scope.explanation().effectiveRoles())
            .containsExactly("REPORT_ADMIN", "REPORT_USER");
        verify(sysRoleMapper).selectBatchIds(List.of(10L, 20L));
    }

    @Test
    @DisplayName("停用用户返回 403")
    void inactiveUserIsForbidden() {
        SysUser user = user(USER_ID);
        user.setStatus(0);
        when(sysUserMapper.selectById(USER_ID)).thenReturn(user);

        assertThatThrownBy(() -> service.resolve(DATASET_ID, USER_ID))
            .isInstanceOf(BizException.class)
            .satisfies(ex -> assertThat(((BizException) ex).getCode()).isEqualTo(403));
    }

    @Test
    @DisplayName("缺少执行用户身份返回 401")
    void nullUserIsUnauthorized() {
        assertThatThrownBy(() -> service.resolve(DATASET_ID, null))
            .isInstanceOf(BizException.class)
            .satisfies(ex -> assertThat(((BizException) ex).getCode()).isEqualTo(401));
    }

    @Test
    @DisplayName("roleCode 只返回普通角色集合，并与解释参数一致")
    void roleCodeReturnsOnlyOrdinaryRoles() {
        activeUserWithRoles(USER_ID, 10L, 20L);
        ReportDataScopeRule rule = rule(5L, "role_code", "IN", "#{roleCode}");
        rule.setRoleId(10L);
        when(ruleMapper.selectByDatasetIdAndRoles(DATASET_ID, USER_ID)).thenReturn(List.of(rule));

        ResolvedDataScope scope = service.resolve(DATASET_ID, USER_ID);

        assertThat(scope.params()).containsEntry("_scope_5", List.of("REPORT_ADMIN", "REPORT_USER"));
        assertThat(scope.explanation().params())
            .containsEntry("_scope_5", List.of("REPORT_ADMIN", "REPORT_USER"));
    }

    @Test
    @DisplayName("roleCode 占位符只允许 IN")
    void roleCodePlaceholderRequiresInOperator() {
        activeUserWithRoles(USER_ID, 10L);
        when(datasetMapper.selectById(DATASET_ID)).thenReturn(dataset());
        DataScopeRuleRequest req = new DataScopeRuleRequest();
        req.setFieldName("role_code");
        req.setOperator("=");
        req.setValueExpr("#{roleCode}");

        assertThatThrownBy(() -> service.createRule(DATASET_ID, req))
            .isInstanceOf(BizException.class)
            .hasMessageContaining("roleCode 占位符仅支持 IN");
        verify(ruleMapper, never()).insert(any());
    }

    @Test
    @DisplayName("解释接口与执行使用同一身份解析，不允许非所有者查看")
    void managementExplanationEnforcesOwnership() {
        activeUserWithRoles(USER_ID, 10L);
        ReportDataset otherOwner = dataset();
        otherOwner.setOwnerId(99L);
        when(datasetMapper.selectById(DATASET_ID)).thenReturn(otherOwner);

        assertThatThrownBy(() -> service.explainForManagement(DATASET_ID))
            .isInstanceOf(BizException.class)
            .hasMessageContaining("仅 Dataset 所有者");
    }

    @Test
    @DisplayName("预览保留 Dataset 业务占位符，WHERE 在 LIMIT 之前")
    void previewPreservesPlaceholdersAndClauseOrder() {
        activeUserWithRoles(USER_ID, 10L);
        ReportDataset ds = dataset();
        ds.setSqlTemplate("SELECT id, region_code FROM orders WHERE status = #{status} ORDER BY id");
        when(datasetMapper.selectById(DATASET_ID)).thenReturn(ds);
        ReportDataScopeRule roleRule = rule(7L, "region_code", "=", "#{userId}");
        roleRule.setRoleId(10L);
        when(ruleMapper.selectByDatasetIdAndRoles(DATASET_ID, USER_ID)).thenReturn(List.of(roleRule));
        when(sysRoleMapper.selectBatchIds(List.of(10L))).thenReturn(List.of(role("REPORT_ADMIN")));
        when(sqlExecutor.execute(eq(100L), any(), any(), eq(10), eq(10)))
            .thenReturn(new ExecutionResult(List.of(), List.of(), 0, 1L, ""));

        Map<String, Object> result = service.preview(DATASET_ID);

        String sql = (String) result.get("sql");
        assertThat(sql).contains("status = #{status}");
        assertThat(sql.indexOf(" WHERE (region_code")).isGreaterThan(sql.indexOf(") ds"));
        assertThat(sql).endsWith(" LIMIT 10");
        assertThat(result.get("params")).isEqualTo(Map.of("_scope_7", USER_ID));
        assertThat(result.get("explanation")).isInstanceOf(DataScopeExplanation.class);
    }

    @Test
    @DisplayName("规则管理列表返回全量配置，不按当前用户角色过滤")
    void listRulesReturnsAllConfiguredRules() {
        activeUserWithRoles(USER_ID, 10L);
        ReportDataScopeRule global = rule(1L, "tenant_id", "=", "1");
        ReportDataScopeRule roleRule = rule(2L, "owner_id", "=", "#{userId}");
        roleRule.setRoleId(20L);
        when(datasetMapper.selectById(DATASET_ID)).thenReturn(dataset());
        when(ruleMapper.selectByDatasetId(DATASET_ID)).thenReturn(List.of(global, roleRule));
        when(sysRoleMapper.selectById(20L)).thenReturn(role("REPORT_USER"));

        List<DataScopeRuleVO> rules = service.listRules(DATASET_ID);

        assertThat(rules).hasSize(2);
        assertThat(rules.get(1).getRoleName()).isEqualTo("普通用户 (REPORT_USER)");
    }

    private void activeUserWithRoles(Long userId, Long... roleIds) {
        SysUser user = user(userId);
        when(sysUserMapper.selectById(userId)).thenReturn(user);
        List<SysUserRole> bindings = java.util.Arrays.stream(roleIds)
            .map(roleId -> {
                SysUserRole binding = new SysUserRole();
                binding.setUserId(userId);
                binding.setRoleId(roleId);
                return binding;
            })
            .toList();
        when(sysUserRoleMapper.selectByUserId(userId)).thenReturn(bindings);
        List<Long> ids = java.util.Arrays.stream(roleIds).distinct().toList();
        if (!ids.isEmpty()) {
            List<SysRole> roles = ids.stream().map(this::roleById).toList();
            when(sysRoleMapper.selectBatchIds(ids)).thenReturn(roles);
        }
    }

    private SysUser user(Long id) {
        SysUser user = new SysUser();
        user.setId(id);
        user.setUsername("tester");
        user.setDeptId(10L);
        user.setStatus(1);
        return user;
    }

    private SysRole role(String code) {
        SysRole role = new SysRole();
        role.setId(10L);
        role.setCode(code);
        role.setName(switch (code) {
            case "SUPER_ADMIN" -> "超级管理员";
            case "REPORT_ADMIN" -> "报表管理员";
            default -> "普通用户";
        });
        return role;
    }

    private SysRole roleById(Long id) {
        SysRole role = switch (id.intValue()) {
            case 1 -> role("SUPER_ADMIN");
            case 20 -> role("REPORT_USER");
            default -> role("REPORT_ADMIN");
        };
        role.setId(id);
        return role;
    }

    private void mockLogin(Long userId, List<String> roles) {
        LoginUser login = new LoginUser(userId, "tester", null, roles, true);
        login.setDeptId(10L);
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(login, null, login.getAuthorities()));
    }

    private ReportDataScopeRule rule(Long id, String fieldName, String operator, String valueExpr) {
        ReportDataScopeRule rule = new ReportDataScopeRule();
        rule.setId(id);
        rule.setDatasetId(DATASET_ID);
        rule.setFieldName(fieldName);
        rule.setOperator(operator);
        rule.setValueExpr(valueExpr);
        rule.setLogicOp("AND");
        return rule;
    }

    private ReportDataset dataset() {
        ReportDataset ds = new ReportDataset();
        ds.setId(DATASET_ID);
        ds.setOwnerId(USER_ID);
        ds.setName("测试数据集");
        ds.setCode("TEST_DS");
        ds.setSqlTemplate("SELECT * FROM demo");
        ds.setDatasourceId(100L);
        ds.setStatus(1);
        return ds;
    }
}
