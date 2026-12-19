/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.menu;

import com.customreport.common.TenantContext;
import com.customreport.common.contract.TenantFeatureEntitlements;
import com.customreport.config.TenantDeploymentProperties;
import com.customreport.module.license.LicenseFeature;
import com.customreport.module.license.LicenseService;
import com.customreport.module.menu.entity.SysMenu;
import com.customreport.module.menu.mapper.SysMenuMapper;
import com.customreport.security.LoginUser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 内置菜单必须显式绑定授权标识，未知标识必须保守锁定。
 */
class MenuLicenseMappingTest {

    private static final long BUSINESS_TENANT = 23L;

    private final SysMenuMapper menus = mock(SysMenuMapper.class);
    private final LicenseService license = mock(LicenseService.class);
    private final TenantFeatureEntitlements entitlements = mock(TenantFeatureEntitlements.class);
    private final MenuService service = new MenuService(menus, license, entitlements,
            new TenantDeploymentProperties(), null, null);

    @BeforeEach
    void login() {
        when(entitlements.allowsMenu(any(), any(), anyBoolean())).thenReturn(true);
        when(entitlements.activeFeatureKeys(BUSINESS_TENANT)).thenReturn(Set.of());
        var user = new LoginUser(7L, "sample", null, List.of("SUPER_ADMIN"), true);
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(user, null, List.of()));
    }

    @AfterEach
    void logout() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void everyEnhancedBuiltInPageCarriesItsExplicitLicenseKey() {
        Map<String, String> byPath = MenuDefaults.rows().stream()
                .filter(row -> row.getPath() != null)
                .filter(row -> row.getFeatureKey() != null)
                .collect(Collectors.toMap(SysMenu::getPath, SysMenu::getFeatureKey));

        assertThat(byPath).containsAllEntriesOf(Map.ofEntries(
                Map.entry("/subscriptions", "subscription"),
                Map.entry("/alert-rules", "alert"),
                Map.entry("/print-templates", "print"),
                Map.entry("/schedules", "schedule"),
                Map.entry("/lineage", "lineage"),
                Map.entry("/embed-tokens", "embed"),
                Map.entry("/integration", "openapi"),
                Map.entry("/screens", "screen"),
                Map.entry("/data-collections", "datacollection"),
                Map.entry("/approvals", "approval"),
                Map.entry("/leave-requests", "approval"),
                Map.entry("/ai-assistant", "ai"),
                Map.entry("/admin/identity", "identity"),
                Map.entry("/admin/tenants", "tenant")));
    }

    @Test
    void builtInBasicPagesStayOutsideLicenseGating() {
        Map<String, String> byPath = MenuDefaults.rows().stream()
                .filter(row -> row.getPath() != null)
                .filter(row -> row.getFeatureKey() == null)
                .collect(Collectors.toMap(SysMenu::getPath, SysMenu::getCode));

        assertThat(byPath).containsKeys("/home", "/my-reports", "/dashboards", "/reports");
        assertThat(byPath).doesNotContainKeys("/screens", "/data-collections", "/approvals",
                "/ai-assistant", "/admin/identity", "/admin/tenants");
    }

    @Test
    void unknownFeatureKeyOnConfiguredMenuFailsClosed() {
        SysMenu menu = new SysMenu();
        menu.setId(1L);
        menu.setCode("future-feature");
        menu.setPath("/future-feature");
        menu.setMenuType("MENU");
        menu.setFeatureKey("future_key");
        menu.setLockedBehavior("LOCK");
        menu.setEnabled(true);
        menu.setVisible(true);
        when(menus.selectList(any())).thenReturn(List.of(menu));

        SysMenu tree = current(BUSINESS_TENANT);

        // 未登记的授权标识不能视为基础功能放行
        assertThat(tree.isLocked()).isTrue();
        assertThat(tree.isAccessible()).isFalse();
    }

    @Test
    void enhancedMenuWithoutResolvableLicenseStaysLockedButVisible() {
        SysMenu menu = new SysMenu();
        menu.setId(1L);
        menu.setCode("screens");
        menu.setPath("/screens");
        menu.setMenuType("MENU");
        menu.setLockedBehavior("LOCK");
        menu.setEnabled(true);
        menu.setVisible(true);
        when(menus.selectList(any())).thenReturn(List.of(menu));

        SysMenu tree = current(BUSINESS_TENANT);

        assertThat(tree.isLocked()).isTrue();
        assertThat(tree.isAccessible()).isFalse();
        assertThat(tree.getVisible()).isTrue();
    }

    private SysMenu current(long tenantId) {
        try (var scope = TenantContext.open(tenantId, "test")) {
            return service.current().getFirst();
        }
    }
}
