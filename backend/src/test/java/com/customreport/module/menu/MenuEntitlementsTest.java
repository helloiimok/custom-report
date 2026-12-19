/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.menu;

import com.customreport.common.BizException;
import com.customreport.common.TenantContext;
import com.customreport.config.TenantDeploymentProperties;
import com.customreport.module.license.LicenseFeature;
import com.customreport.module.license.LicenseService;
import com.customreport.module.menu.entity.SysMenu;
import com.customreport.module.menu.mapper.SysMenuMapper;
import com.customreport.common.contract.TenantFeatureEntitlements;
import com.customreport.security.LoginUser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class MenuEntitlementsTest {
    private static final long BUSINESS_TENANT = 23L;
    private final SysMenuMapper menus = mock(SysMenuMapper.class);
    private final LicenseService license = mock(LicenseService.class);
    private final TenantFeatureEntitlements entitlements = mock(TenantFeatureEntitlements.class);
    private final MenuService service = new MenuService(menus, license, entitlements,
            new TenantDeploymentProperties(), null, null);

    @BeforeEach
    void login() {
        when(entitlements.allowsMenu(any(), any(), anyBoolean())).thenReturn(true);
        var user = new LoginUser(7L, "sample", null, List.of("SUPER_ADMIN"), true);
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(user, null, List.of()));
    }

    @AfterEach
    void logout() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void allowsScheduledMenuWhenDeploymentAndTenantBothHaveFeature() {
        when(license.hasFeature(LicenseFeature.SCHEDULE)).thenReturn(true);
        when(entitlements.activeFeatureKeys(BUSINESS_TENANT)).thenReturn(Set.of("schedule"));
        stubMenu("LOCK");

        SysMenu menu = current(BUSINESS_TENANT);
        assertThat(menu.isLocked()).isFalse();
        assertThat(menu.isAccessible()).isTrue();
        assertThat(menu.getVisible()).isTrue();
    }

    @Test
    void hidesLicensedMenuWhenTenantDoesNotHaveFeatureAndHiddenBehaviorIsConfigured() {
        when(license.hasFeature(LicenseFeature.SCHEDULE)).thenReturn(true);
        when(entitlements.activeFeatureKeys(BUSINESS_TENANT)).thenReturn(Set.of());
        stubMenu("HIDE");

        SysMenu menu = current(BUSINESS_TENANT);
        assertThat(menu.isLocked()).isTrue();
        assertThat(menu.isAccessible()).isFalse();
        assertThat(menu.getVisible()).isFalse();
    }

    @ParameterizedTest
    @ValueSource(ints = {403, 409})
    void keepsMenuVisibleButLockedForKnownSubscriptionErrors(int code) {
        when(license.hasFeature(LicenseFeature.SCHEDULE)).thenReturn(true);
        when(entitlements.activeFeatureKeys(BUSINESS_TENANT)).thenThrow(new BizException(code, "套餐异常"));
        stubMenu("LOCK");

        SysMenu menu = current(BUSINESS_TENANT);
        assertThat(menu.isLocked()).isTrue();
        assertThat(menu.isAccessible()).isFalse();
        assertThat(menu.getVisible()).isTrue();
    }

    @Test
    void propagatesOtherSubscriptionErrorsBeforeReadingMenus() {
        var failure = new BizException(500, "套餐查询失败");
        when(entitlements.activeFeatureKeys(BUSINESS_TENANT)).thenThrow(failure);

        assertThatThrownBy(() -> current(BUSINESS_TENANT)).isSameAs(failure);
        verifyNoInteractions(menus, license);
    }

    @Test
    void requiresDeploymentLicenseEvenWhenPlatformTenantSkipsSubscription() {
        stubMenu("LOCK");

        SysMenu menu = current(TenantContext.PLATFORM_TENANT_ID);
        assertThat(menu.isLocked()).isTrue();
        assertThat(menu.isAccessible()).isFalse();
        verify(entitlements, never()).activeFeatureKeys(anyLong());
    }

    @Test
    void preservesBaseRoleFloorAndAncestorRestrictions() {
        var parent = new SysMenu();
        parent.setId(10L);
        parent.setMenuType("DIR");
        parent.setEnabled(false);
        parent.setVisible(true);
        var child = new SysMenu();
        child.setId(11L);
        child.setParentId(10L);
        child.setCode("reports");
        child.setPath("/reports");
        child.setMenuType("MENU");
        child.setEnabled(true);
        child.setVisible(true);
        when(menus.selectList(any())).thenReturn(List.of(parent, child));

        SysMenu tree = current(1L);
        assertThat(tree.getVisible()).isFalse();
        assertThat(tree.getChildren().getFirst().isAccessible()).isFalse();
        assertThat(tree.getChildren().getFirst().getVisible()).isFalse();

        parent.setEnabled(true);
        parent.setVisible(true);
        child.setVisible(true);
        var ordinaryUser = new LoginUser(8L, "reader", null, List.of("USER"), false);
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(ordinaryUser, null, List.of()));
        assertThat(current(1L).getChildren().getFirst().isAccessible()).isFalse();
    }

    private SysMenu current(long tenantId) {
        try (var scope = TenantContext.open(tenantId, "test")) {
            return service.current().getFirst();
        }
    }

    private void stubMenu(String lockedBehavior) {
        var menu = new SysMenu();
        menu.setId(1L);
        menu.setCode("schedules");
        menu.setPath("/schedules");
        menu.setMenuType("MENU");
        menu.setLockedBehavior(lockedBehavior);
        menu.setEnabled(true);
        menu.setVisible(true);
        when(menus.selectList(any())).thenReturn(List.of(menu));
    }
}
