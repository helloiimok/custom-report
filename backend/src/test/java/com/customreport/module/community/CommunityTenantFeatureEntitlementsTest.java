package com.customreport.module.community;

import com.customreport.common.BizException;
import com.customreport.common.TenantContext;
import com.customreport.common.contract.TenantFeatureEntitlements;
import com.customreport.config.TenantDeploymentMode;
import com.customreport.config.TenantDeploymentProperties;
import com.customreport.module.license.LicenseFeature;
import com.customreport.module.license.LicenseFeatureInterceptor;
import com.customreport.module.license.LicenseService;
import com.customreport.module.license.RequiresFeature;
import com.customreport.module.menu.MenuService;
import com.customreport.module.menu.entity.SysMenu;
import com.customreport.module.menu.mapper.SysMenuMapper;
import com.customreport.common.tenant.EnabledTenantLookup;
import com.customreport.common.tenant.TenantDescriptor;
import com.customreport.security.LoginUser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.method.HandlerMethod;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class CommunityTenantFeatureEntitlementsTest {
    private final TenantDeploymentProperties deployment = new TenantDeploymentProperties();
    private final EnabledTenantLookup tenants = mock(EnabledTenantLookup.class);
    private final SysMenuMapper menus = mock(SysMenuMapper.class);
    private final LicenseService license = mock(LicenseService.class);

    private ApplicationContextRunner context(boolean marked) {
        if (deployment.getMode() == null) deployment.setMode(TenantDeploymentMode.SINGLE);
        deployment.setDefaultCode("business");
        var tenant = new TenantDescriptor(37L, "business");
        when(tenants.requireEnabled("business")).thenReturn(tenant);
        return new ApplicationContextRunner()
            .withBean(TenantDeploymentProperties.class, () -> deployment)
            .withBean(EnabledTenantLookup.class, () -> tenants)
            .withUserConfiguration(communityConfiguration())
            .withInitializer(ctx -> ((GenericApplicationContext) ctx).setResourceLoader(new DefaultResourceLoader() {
                @Override
                public Resource getResource(String path) {
                    if (path.equals("classpath:META-INF/customreport/community-channel")) {
                        return marked ? new ByteArrayResource(new byte[0]) : new FileSystemResource("/nonexistent-community-marker");
                    }
                    return super.getResource(path);
                }
            }));
    }

    @AfterEach
    void clearLogin() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void ordinarySingleBuildDoesNotInstallCommunityEntitlements() {
        context(false).run(ctx -> assertThat(ctx).doesNotHaveBean(TenantFeatureEntitlements.class));
    }

    @Test
    void communityBuildRejectsPlatformDeployment() {
        deployment.setMode(TenantDeploymentMode.PLATFORM);
        context(true).run(ctx -> assertThat(ctx).hasFailed());
    }

    @Test
    void nonPlatformBoundTenantHasNoEnhancedFeatures() {
        context(true).run(ctx -> {
            var entitlements = ctx.getBean(TenantFeatureEntitlements.class);
            try (var ignored = TenantContext.open(37L, "business")) {
                assertThat(entitlements.activeFeatureKeys(37L)).isEmpty();
                assertThatThrownBy(() -> entitlements.requireFeature("schedule"))
                    .isInstanceOfSatisfying(BizException.class, e -> assertThat(e.getCode()).isEqualTo(403));
            }
        });
    }

    @Test
    void menuUsesManifestForCodesAndPathsIncludingFeaturesWithoutLicenseKeys() {
        context(true).run(ctx -> {
            login(List.of("SUPER_ADMIN", "PLATFORM_OPERATOR"));
            var rows = new ArrayList<SysMenu>();
            rows.add(menu(1L, "reports", "/reports", null));
            rows.add(menu(2L, "screens", "/screens", null));
            rows.add(menu(3L, "approvals", "/approvals", null));
            rows.add(menu(4L, "admin-identity", "/admin/identity", null));
            rows.add(menu(5L, "ai-assistant", "/ai-assistant", null));
            rows.add(menu(6L, "admin-access", "/admin/access", null));
            rows.add(menu(7L, "reports", "/screens", null));
            rows.add(menu(8L, "screens", "/reports", null));
            rows.add(menu(9L, "schedules", "/schedules", null));
            rows.add(menu(10L, "group", null, null));
            rows.getLast().setMenuType("DIR");
            rows.add(menu(11L, "dicts", "/dicts", 10L));
            rows.add(menu(12L, "enhanced-group", null, null));
            rows.getLast().setMenuType("DIR");
            rows.add(menu(13L, "data-collections", "/data-collections", 12L));
            when(menus.selectList(any())).thenReturn(rows);
            when(license.hasFeature(any())).thenReturn(true);
            try (var ignored = TenantContext.open(37L, "business")) {
                var result = service(ctx.getBean(TenantFeatureEntitlements.class)).current();
                assertThat(result.stream().filter(m -> Boolean.TRUE.equals(m.getVisible())).map(SysMenu::getCode))
                    .containsExactly("reports", "admin-access", "group");
                assertThat(result.getFirst().isAccessible()).isTrue();
                assertThat(result.stream().filter(m -> "group".equals(m.getCode())).findFirst().orElseThrow()
                    .getChildren().getFirst().isAccessible()).isTrue();
                assertThat(result.stream().filter(m -> "screens".equals(m.getCode())))
                    .allSatisfy(m -> assertThat(m.isAccessible()).isFalse());
            }
        });
    }

    @Test
    void communityMenuContractKeepsEveryManifestEntryAndRejectsEveryExtendedEntry() {
        context(true).run(ctx -> {
            login(List.of("SUPER_ADMIN", "PLATFORM_OPERATOR"));
            when(tenants.requireEnabled("business")).thenReturn(new TenantDescriptor(1L, "business"));
            var rows = new ArrayList<SysMenu>();
            var community = manifestEntries("community.menu_codes", "community.frontend_routes");
            var id = 1L;
            for (Map.Entry<String, String> entry : community.entrySet()) {
                rows.add(menu(id++, entry.getKey(), entry.getValue(), null));
            }
            var extended = Map.of(
                "schedules", "/schedules", "screens", "/screens", "data-collections", "/data-collections",
                "admin-identity", "/admin/identity", "admin-tenants", "/admin/tenants",
                "subscriptions", "/subscriptions", "alert-rules", "/alert-rules");
            for (Map.Entry<String, String> entry : extended.entrySet()) {
                rows.add(menu(id++, entry.getKey(), entry.getValue(), null));
            }
            when(menus.selectList(any())).thenReturn(rows);
            when(license.hasFeature(any())).thenReturn(true);
            var entitlements = ctx.getBean(TenantFeatureEntitlements.class);
            try (var ignored = TenantContext.open(1L, "business")) {
                var result = service(entitlements).current();
                var accessible = result.stream().filter(SysMenu::isAccessible)
                    .collect(java.util.stream.Collectors.toMap(SysMenu::getCode, SysMenu::getPath));
                assertThat(accessible).containsAllEntriesOf(community);
                assertThat(accessible.keySet()).doesNotContainAnyElementsOf(extended.keySet());
            }
        });
    }

    @Test
    void menusFailClosedForOtherTenantEvenForPlatformId() {
        context(true).run(ctx -> {
            login(List.of("SUPER_ADMIN"));
            var service = service(ctx.getBean(TenantFeatureEntitlements.class));
            try (var ignored = TenantContext.open(1L, "default")) {
                assertThatThrownBy(service::current)
                    .isInstanceOfSatisfying(BizException.class, e -> assertThat(e.getCode()).isEqualTo(403));
            }
        });
    }

    @Test
    void nonPlatformDefaultTenantDoesNotGainGlobalMenuAdministration() {
        context(true).run(ctx -> {
            login(List.of("SUPER_ADMIN"));
            when(menus.selectList(any())).thenReturn(List.of(menu(1L, "admin-menus", "/admin/menus", null)));
            try (var ignored = TenantContext.open(37L, "business")) {
                var service = service(ctx.getBean(TenantFeatureEntitlements.class));
                assertThat(service.current().getFirst().isAccessible()).isFalse();
                assertThatThrownBy(service::adminTree)
                    .isInstanceOfSatisfying(BizException.class, e -> assertThat(e.getCode()).isEqualTo(403));
            }
        });
    }

    @Test
    void realInterceptorRejectsEnhancedFeatureEvenIfLicenseAllowsItForPlatformTenant() {
        context(true).run(ctx -> {
            var interceptor = new LicenseFeatureInterceptor(license, ctx.getBean(TenantFeatureEntitlements.class));
            try (var ignored = TenantContext.open(1L, "default")) {
                var handler = new HandlerMethod(new Endpoint(), Endpoint.class.getMethod("handle"));
                assertThatThrownBy(() -> interceptor.preHandle(null, null, handler))
                    .isInstanceOfSatisfying(BizException.class, e -> assertThat(e.getCode()).isEqualTo(403));
            }
        });
    }

    @Test
    void boundPlatformTenantRetainsMenuAdminButNotEnhancedFeatures() {
        context(true).run(ctx -> {
            var tenant = new TenantDescriptor(1L, "business");
            when(tenants.requireEnabled("business")).thenReturn(tenant);
            login(List.of("SUPER_ADMIN"));
            when(menus.selectList(any())).thenReturn(List.of(menu(1L, "admin-menus", "/admin/menus", null)));
            var entitlements = ctx.getBean(TenantFeatureEntitlements.class);
            try (var ignored = TenantContext.open(1L, "business")) {
                assertThat(service(entitlements).current().getFirst().isAccessible()).isTrue();
                assertThat(service(entitlements).adminTree()).hasSize(1);
                assertThatThrownBy(() -> entitlements.requireFeature("schedule"))
                    .isInstanceOfSatisfying(BizException.class, e -> assertThat(e.getCode()).isEqualTo(403));
            }
        });
    }

    @Test
    void communityMenuRetainsStaticRoleFloorAndDisabledAncestors() {
        context(true).run(ctx -> {
            var parent = menu(1L, "custom-directory", null, null);
            parent.setMenuType("DIR");
            var report = menu(2L, "reports", "/reports", 1L);
            when(menus.selectList(any())).thenReturn(List.of(parent, report));
            login(List.of("USER"));
            try (var ignored = TenantContext.open(37L, "business")) {
                var service = service(ctx.getBean(TenantFeatureEntitlements.class));
                assertThat(service.current().getFirst().getChildren().getFirst().isAccessible()).isFalse();
                login(List.of("SUPER_ADMIN"));
                parent.setEnabled(false);
                parent.setVisible(true);
                report.setVisible(true);
                var directory = service.current().getFirst();
                assertThat(directory.getVisible()).isFalse();
                assertThat(directory.getChildren().getFirst().getVisible()).isFalse();
                assertThat(directory.getChildren().getFirst().isAccessible()).isFalse();
            }
        });
    }

    @Test
    void disabledDefaultTenantIsRejectedRatherThanTreatedAsAnEmptySubscription() {
        context(true).run(ctx -> {
            login(List.of("SUPER_ADMIN"));
            when(tenants.requireEnabled("business")).thenThrow(new BizException(403, "租户已停用"));
            try (var ignored = TenantContext.open(37L, "business")) {
                assertThatThrownBy(() -> service(ctx.getBean(TenantFeatureEntitlements.class)).current())
                    .isInstanceOfSatisfying(BizException.class, e -> assertThat(e.getCode()).isEqualTo(403));
            }
        });
    }

    private static Class<?> communityConfiguration() {
        return CommunityTenantFeatureEntitlements.class;
    }

    private static Map<String, String> manifestEntries(String codesKey, String routesKey) {
        var yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(new ClassPathResource("META-INF/customreport/community-release.yml"));
        Properties properties = yaml.getObject();
        assertThat(properties).isNotNull();
        Set<String> routes = properties.stringPropertyNames().stream()
            .filter(key -> key.matches(java.util.regex.Pattern.quote(routesKey) + "\\[\\d+\\]"))
            .map(properties::getProperty)
            .collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));
        Set<String> codes = properties.stringPropertyNames().stream()
            .filter(key -> key.matches(java.util.regex.Pattern.quote(codesKey) + "\\[\\d+\\]"))
            .map(properties::getProperty)
            .collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));
        assertThat(routes).isNotEmpty();
        assertThat(codes).isNotEmpty();
        var entries = new LinkedHashMap<String, String>();
        for (String code : codes) {
            String path = switch (code) {
                case "admin-menus" -> "/admin/menus";
                case "admin-access" -> "/admin/access";
                default -> "/" + code;
            };
            assertThat(routes).as("社区菜单 %s 的路由声明", code).contains(path);
            entries.put(code, path);
        }
        return entries;
    }

    private MenuService service(TenantFeatureEntitlements entitlements) {
        return new MenuService(menus, license, entitlements, deployment, null, null);
    }

    private static void login(List<String> roles) {
        var user = new LoginUser(7L, "sample", null, roles, true);
        SecurityContextHolder.getContext().setAuthentication(
            UsernamePasswordAuthenticationToken.authenticated(user, null, List.of()));
    }

    private static SysMenu menu(long id, String code, String path, Long parent) {
        var menu = new SysMenu();
        menu.setId(id);
        menu.setCode(code);
        menu.setPath(path);
        menu.setParentId(parent);
        menu.setMenuType("MENU");
        menu.setVisible(true);
        menu.setEnabled(true);
        menu.setLockedBehavior("LOCK");
        return menu;
    }

    public static class Endpoint {
        @RequiresFeature(LicenseFeature.SCHEDULE)
        public void handle() {}
    }
}
