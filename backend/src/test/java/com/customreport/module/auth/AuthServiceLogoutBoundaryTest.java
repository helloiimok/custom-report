/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.auth;

import com.customreport.common.contract.UpstreamLogoutUrlResolver;
import com.customreport.config.TenantDeploymentProperties;
import com.customreport.common.tenant.EnabledTenantLookup;
import com.customreport.module.user.mapper.SysUserMapper;
import com.customreport.module.user.service.UserAuthorizationService;
import com.customreport.security.JwtUtil;
import com.customreport.security.LoginUser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.AutowireCapableBeanFactory;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AuthServiceLogoutBoundaryTest {
    private static final long USER_ID = 23L;
    private final UpstreamLogoutUrlResolver upstream = mock(UpstreamLogoutUrlResolver.class);
    private final UserAuthorizationService authorization = mock(UserAuthorizationService.class);

    @BeforeEach
    void authenticate() {
        LoginUser user = new LoginUser(USER_ID, "sample", null, List.of(), true);
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(user, null, List.of()));
    }

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void resolvesUpstreamAddressBeforeInvalidatingLocalSessions() {
        String url = "https://identity.example.test/logout";
        when(upstream.endSessionUrl(USER_ID)).thenReturn(url);

        assertThat(authService().logout().endSessionUrl()).isEqualTo(url);

        var order = inOrder(upstream, authorization);
        order.verify(upstream).endSessionUrl(USER_ID);
        order.verify(authorization).invalidateSessions(USER_ID);
    }

    @Test
    void stillInvalidatesSessionsWhenUpstreamHasNoAddress() {
        assertThat(authService().logout().endSessionUrl()).isNull();
        verify(authorization).invalidateSessions(USER_ID);
    }

    @Test
    void preservesExistingExceptionPropagationFromUpstreamLookup() {
        var unavailable = new IllegalStateException("identity storage unavailable");
        when(upstream.endSessionUrl(USER_ID)).thenThrow(unavailable);
        AuthService service = authService();

        assertThatThrownBy(service::logout).isSameAs(unavailable);
        verifyNoInteractions(authorization);
    }

    @Test
    void communityLogoutInvalidatesLocalSessionsWithoutRedirecting() {
        var context = new org.springframework.context.annotation.AnnotationConfigApplicationContext();
        context.addProtocolResolver((path, loader) -> path.equals("classpath:META-INF/customreport/community-channel")
            ? new org.springframework.core.io.ByteArrayResource(new byte[0]) : null);
        context.register(com.customreport.module.community.CommunityLogoutConfiguration.class);
        try (context) {
            context.refresh();
            var resolver = context.getBean(UpstreamLogoutUrlResolver.class);
            assertThat(authService(resolver).logout().endSessionUrl()).isNull();
            verify(authorization).invalidateSessions(USER_ID);
        }
    }

    private AuthService authService() {
        return authService(upstream);
    }

    private AuthService authService(UpstreamLogoutUrlResolver resolver) {
        var beans = new DefaultListableBeanFactory();
        beans.registerSingleton("authenticationManager", mock(AuthenticationManager.class));
        beans.registerSingleton("userMapper", mock(SysUserMapper.class));
        beans.registerSingleton("jwtUtil", mock(JwtUtil.class));
        beans.registerSingleton("passwordEncoder", mock(PasswordEncoder.class));
        beans.registerSingleton("tenantLookup", mock(EnabledTenantLookup.class));
        beans.registerSingleton("tenantDeployment", mock(TenantDeploymentProperties.class));
        beans.registerSingleton("loginTenantResolver", mock(LoginTenantResolver.class));
        beans.registerSingleton("authorizationService", authorization);
        beans.registerSingleton("upstreamLogoutUrlResolver", resolver);
        return (AuthService) beans.autowire(AuthService.class, AutowireCapableBeanFactory.AUTOWIRE_CONSTRUCTOR, true);
    }
}
