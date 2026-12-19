/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.unit;

import com.customreport.common.contract.ReportPermissionStore;
import com.customreport.module.category.entity.ReportCategory;
import com.customreport.module.permission.mapper.SysRoleCategoryMapper;
import com.customreport.module.permission.mapper.SysRoleReportMapper;
import com.customreport.module.permission.service.PermissionService;
import com.customreport.module.user.entity.SysRole;
import com.customreport.module.user.mapper.SysRoleMapper;
import com.customreport.security.LoginUser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.when;

/**
 * PermissionService 单元测试 — 权限继承与可见分类
 *
 * 覆盖:
 * - expandToDescendants: 树形展开 (空列表/单层/多层/循环防护)
 * - visibleCategoryIds: SUPER_ADMIN 免检/普通用户授权/无授权
 * - isSuperAdmin / currentRoles: 角色解析 (含 ROLE_ 前缀过滤)
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("PermissionService — 权限继承与可见分类")
class PermissionServiceTest {

    @Mock
    private SysRoleCategoryMapper roleCategoryMapper;

    @Mock
    private SysRoleReportMapper roleReportMapper;

    @Mock
    private SysRoleMapper roleMapper;

    @Mock
    private ReportPermissionStore permissionStore;

    private PermissionService permissionService;

    @BeforeEach
    void setUp() {
        permissionService = new PermissionService(roleCategoryMapper, roleReportMapper, roleMapper, permissionStore);
    }

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    private void setLoginUser(List<String> roles) {
        LoginUser lu = new LoginUser(1L, "tester", "pwd", roles, true);
        Authentication auth = new UsernamePasswordAuthenticationToken(lu, null, lu.getAuthorities());
        SecurityContextHolder.getContext().setAuthentication(auth);
    }

    private ReportCategory cat(Long id, Long parentId) {
        ReportCategory c = new ReportCategory();
        c.setId(id);
        c.setParentId(parentId);
        c.setName("cat-" + id);
        return c;
    }

    private List<ReportPermissionStore.CategoryReference> refs(List<ReportCategory> categories) {
        return categories.stream()
                .map(c -> new ReportPermissionStore.CategoryReference(c.getId(), c.getParentId()))
                .toList();
    }

    @Nested
    @DisplayName("树形展开 expandToDescendants")
    class ExpandToDescendantsTests {

        @Test
        @DisplayName("null 输入: 返回空集")
        void nullInput() {
            assertThat(permissionService.expandToDescendants(null)).isEmpty();
        }

        @Test
        @DisplayName("空列表输入: 返回空集")
        void emptyInput() {
            assertThat(permissionService.expandToDescendants(Collections.emptyList())).isEmpty();
        }

        @Test
        @DisplayName("单层: 无子节点, 只含自身")
        void singleLevelNoChildren() {
            when(permissionStore.findAllCategories())
                .thenReturn(refs(List.of(cat(1L, 0L), cat(2L, 0L))));
            Set<Long> result = permissionService.expandToDescendants(List.of(1L));
            assertThat(result).containsExactly(1L);
        }

        @Test
        @DisplayName("多层: 父→子→孙 全部展开")
        void multiLevelExpansion() {
            // 树: 1 → 2,3; 2 → 4; 3 → 5; 4 → (无)
            when(permissionStore.findAllCategories())
                .thenReturn(refs(List.of(
                    cat(1L, 0L), cat(2L, 1L), cat(3L, 1L),
                    cat(4L, 2L), cat(5L, 3L)
                )));
            Set<Long> result = permissionService.expandToDescendants(List.of(1L));
            assertThat(result).containsExactlyInAnyOrder(1L, 2L, 3L, 4L, 5L);
        }

        @Test
        @DisplayName("多个根节点: 各自展开")
        void multipleRoots() {
            // 树: 1 → 2; 3 → 4
            when(permissionStore.findAllCategories())
                .thenReturn(refs(List.of(cat(1L, 0L), cat(2L, 1L), cat(3L, 0L), cat(4L, 3L))));
            Set<Long> result = permissionService.expandToDescendants(List.of(1L, 3L));
            assertThat(result).containsExactlyInAnyOrder(1L, 2L, 3L, 4L);
        }

        @Test
        @DisplayName("parentId 为 null: 视为根 (0L)")
        void nullParentIdTreatedAsRoot() {
            ReportCategory c = cat(1L, null);
            when(permissionStore.findAllCategories()).thenReturn(refs(List.of(c)));
            Set<Long> result = permissionService.expandToDescendants(List.of(1L));
            assertThat(result).containsExactly(1L);
        }

        @Test
        @DisplayName("循环引用: 不无限递归 (safety 计数器兜底)")
        void cycleProtection() {
            // 制造循环: 1 → 2 → 1 (数据异常场景)
            when(permissionStore.findAllCategories())
                .thenReturn(refs(List.of(cat(1L, 2L), cat(2L, 1L))));
            // 不应抛 StackOverflowError, 靠 visited set 去重
            Set<Long> result = permissionService.expandToDescendants(List.of(1L));
            assertThat(result).containsExactlyInAnyOrder(1L, 2L);
        }
    }

    @Nested
    @DisplayName("可见分类 visibleCategoryIds")
    class VisibleCategoryIdsTests {

        @Test
        @DisplayName("SUPER_ADMIN: 返回 null (全部可见)")
        void superAdminReturnsNull() {
            setLoginUser(List.of("SUPER_ADMIN"));
            assertThat(permissionService.visibleCategoryIds()).isNull();
        }

        @Test
        @DisplayName("普通用户无授权: 返回空集")
        void noAuthorizationReturnsEmpty() {
            setLoginUser(List.of("REPORT_USER"));
            when(roleMapper.selectList(isNull()))
                .thenReturn(List.of(role(1L, "REPORT_USER")));
            when(roleCategoryMapper.selectCategoryIdsByRoleId(1L))
                .thenReturn(Collections.emptyList());
            assertThat(permissionService.visibleCategoryIds()).isEmpty();
        }

        @Test
        @DisplayName("普通用户有授权: 返回直接授权 + 后代")
        void withAuthorizationIncludesDescendants() {
            setLoginUser(List.of("REPORT_ADMIN"));
            when(roleMapper.selectList(isNull()))
                .thenReturn(List.of(role(1L, "REPORT_ADMIN")));
            when(roleCategoryMapper.selectCategoryIdsByRoleId(1L))
                .thenReturn(List.of(10L));
            // 树: 10 → 11, 12
            when(permissionStore.findAllCategories())
                .thenReturn(refs(List.of(cat(10L, 0L), cat(11L, 10L), cat(12L, 10L))));
            Set<Long> result = permissionService.visibleCategoryIds();
            assertThat(result).containsExactlyInAnyOrder(10L, 11L, 12L);
        }

        @Test
        @DisplayName("多角色: 合并所有角色的授权")
        void multipleRolesMerged() {
            setLoginUser(List.of("ROLE_REPORT_ADMIN", "ROLE_REPORT_USER"));
            when(roleMapper.selectList(isNull()))
                .thenReturn(List.of(role(1L, "REPORT_ADMIN"), role(2L, "REPORT_USER")));
            when(roleCategoryMapper.selectCategoryIdsByRoleId(1L))
                .thenReturn(List.of(10L));
            when(roleCategoryMapper.selectCategoryIdsByRoleId(2L))
                .thenReturn(List.of(20L));
            when(permissionStore.findAllCategories())
                .thenReturn(refs(List.of(cat(10L, 0L), cat(11L, 10L), cat(20L, 0L), cat(21L, 20L))));
            Set<Long> result = permissionService.visibleCategoryIds();
            assertThat(result).containsExactlyInAnyOrder(10L, 11L, 20L, 21L);
        }

        @Test
        @DisplayName("未登录用户: 返回空集")
        void anonymousReturnsEmpty() {
            // SecurityContext 为空
            assertThat(permissionService.visibleCategoryIds()).isEmpty();
        }

        @Test
        @DisplayName("角色 code 在 sys_role 表中不存在: 跳过该角色")
        void unknownRoleSkipped() {
            setLoginUser(List.of("UNKNOWN_ROLE"));
            when(roleMapper.selectList(isNull()))
                .thenReturn(List.of(role(1L, "REPORT_ADMIN")));
            // UNKNOWN_ROLE 不在 sys_role 表中, 不应调用 roleCategoryMapper
            Set<Long> result = permissionService.visibleCategoryIds();
            assertThat(result).isEmpty();
        }
    }

    @Nested
    @DisplayName("角色判断 isSuperAdmin / currentRoles")
    class RoleCheckTests {

        @Test
        @DisplayName("isSuperAdmin: 含 SUPER_ADMIN 角色 → true")
        void isSuperAdminTrue() {
            setLoginUser(List.of("SUPER_ADMIN"));
            assertThat(permissionService.isSuperAdmin()).isTrue();
        }

        @Test
        @DisplayName("isSuperAdmin: 不含 SUPER_ADMIN → false")
        void isSuperAdminFalse() {
            setLoginUser(List.of("REPORT_USER"));
            assertThat(permissionService.isSuperAdmin()).isFalse();
        }

        @Test
        @DisplayName("isSuperAdmin: 未登录 → false")
        void isSuperAdminAnonymous() {
            assertThat(permissionService.isSuperAdmin()).isFalse();
        }

        @Test
        @DisplayName("currentRoles: 过滤 ROLE_ 前缀")
        void currentRolesStripsPrefix() {
            setLoginUser(List.of("ROLE_REPORT_ADMIN", "ROLE_SUPER_ADMIN"));
            List<String> roles = permissionService.currentRoles();
            assertThat(roles).containsExactly("REPORT_ADMIN", "SUPER_ADMIN");
        }

        @Test
        @DisplayName("currentRoles: 无前缀的角色原样返回")
        void currentRolesNoPrefix() {
            setLoginUser(List.of("REPORT_ADMIN"));
            assertThat(permissionService.currentRoles()).containsExactly("REPORT_ADMIN");
        }

        @Test
        @DisplayName("currentRoles: 未登录 → 空列表")
        void currentRolesAnonymous() {
            assertThat(permissionService.currentRoles()).isEmpty();
        }
    }

    private SysRole role(Long id, String code) {
        SysRole r = new SysRole();
        r.setId(id);
        r.setCode(code);
        return r;
    }
}
