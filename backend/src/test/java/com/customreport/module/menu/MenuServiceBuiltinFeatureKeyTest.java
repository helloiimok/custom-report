/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.menu;

import com.customreport.common.TenantContext;
import com.customreport.common.contract.TenantFeatureEntitlements;
import com.customreport.config.TenantDeploymentProperties;
import com.customreport.infra.audit.AdminAuditService;
import com.customreport.module.license.LicenseService;
import com.customreport.module.menu.dto.MenuRequest;
import com.customreport.module.menu.entity.SysMenu;
import com.customreport.module.menu.mapper.SysMenuMapper;
import com.customreport.module.user.dto.AdminRoleVO;
import com.customreport.module.user.service.RoleAdminService;
import com.customreport.security.LoginUser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 内置页面在历史数据库中的 feature_key 可能为空；内置定义是权威来源，
 * 因此读取与保存都必须以内置定义为准，不能因旧数据为空而把增强页面降级为基础功能，
 * 也不能让管理员编辑内置页面时报"降低授权要求"。
 */
class MenuServiceBuiltinFeatureKeyTest {

    private final SysMenuMapper menus = mock(SysMenuMapper.class);
    private final LicenseService license = mock(LicenseService.class);
    private final TenantFeatureEntitlements entitlements = mock(TenantFeatureEntitlements.class);
    private final RoleAdminService roles = mock(RoleAdminService.class);
    private final AdminAuditService audit = mock(AdminAuditService.class);
    private final MenuService service = new MenuService(menus, license, entitlements,
            new TenantDeploymentProperties(), roles, audit);

    @BeforeEach
    void login() {
        when(entitlements.allowsMenu(any(), any(), anyBoolean())).thenReturn(true);
        var user = new LoginUser(7L, "sample", null, List.of("SUPER_ADMIN"), true);
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(user, null, List.of()));
        var options = new AdminRoleVO();
        options.setCode("SUPER_ADMIN");
        when(roles.options()).thenReturn(List.of(options));
    }

    @AfterEach
    void logout() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void currentReportsBuiltInLicenseKeyEvenWhenStoredRowHasNone() {
        when(menus.selectList(any())).thenReturn(List.of(stored("screens", "/screens", null)));

        SysMenu menu = current();

        assertThat(menu.getFeatureKey()).isEqualTo("screen");
        assertThat(menu.isLocked()).isTrue();
        assertThat(menu.isAccessible()).isFalse();
    }

    @Test
    void savingBuiltInPageWithoutStoredKeyAlignsToBuiltInDefinition() {
        SysMenu stored = stored("screens", "/screens", null);
        stored.setTitle("数据大屏");
        when(menus.selectById(1L)).thenReturn(stored);
        when(menus.selectList(any())).thenReturn(List.of(stored));

        MenuRequest request = new MenuRequest();
        request.setCode("screens");
        request.setTitle("数据大屏（改）");
        request.setPath("/screens");
        request.setIcon("Monitor");
        request.setCategory("COMMON");
        request.setMenuType("MENU");
        request.setFeatureKey(null);
        request.setRequiredRoles("");
        request.setPlatformOnly(false);
        request.setSortOrder(25);
        request.setVisible(true);
        request.setEnabled(true);
        request.setLockedBehavior("LOCK");
        request.setRemark("");

        try (var scope = TenantContext.open(1L, "default")) {
            service.save(1L, request, null);
        }

        ArgumentCaptor<SysMenu> saved = ArgumentCaptor.forClass(SysMenu.class);
        verify(menus).updateById(saved.capture());
        assertThat(saved.getValue().getTitle()).isEqualTo("数据大屏（改）");
        assertThat(saved.getValue().getFeatureKey()).isEqualTo("screen");
    }

    private SysMenu current() {
        try (var scope = TenantContext.open(23L, "test")) {
            return service.current().getFirst();
        }
    }

    private SysMenu stored(String code, String path, String featureKey) {
        SysMenu menu = new SysMenu();
        menu.setId(1L);
        menu.setCode(code);
        menu.setTitle("数据大屏");
        menu.setPath(path);
        menu.setIcon("Monitor");
        menu.setCategory("COMMON");
        menu.setMenuType("MENU");
        menu.setFeatureKey(featureKey);
        menu.setRequiredRoles("");
        menu.setPlatformOnly(false);
        menu.setSortOrder(25);
        menu.setVisible(true);
        menu.setEnabled(true);
        menu.setBuiltin(true);
        menu.setLockedBehavior("LOCK");
        menu.setRemark("");
        return menu;
    }
}
