package com.customreport.module.community;

import com.customreport.common.BizException;
import com.customreport.common.TenantContext;
import com.customreport.common.contract.ResourceCreationQuota;
import com.customreport.config.TenantDeploymentMode;
import com.customreport.config.TenantDeploymentProperties;
import com.customreport.module.license.LicenseQuotaService;
import com.customreport.common.tenant.EnabledTenantLookup;
import com.customreport.common.tenant.TenantDescriptor;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.core.io.Resource;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class CommunityResourceCreationQuotaTest {
    private final EnabledTenantLookup tenants = mock(EnabledTenantLookup.class);
    private final LicenseQuotaService license = mock(LicenseQuotaService.class);
    private final TenantDeploymentProperties deployment = new TenantDeploymentProperties();

    private ApplicationContextRunner context(boolean community) {
        var runner = new ApplicationContextRunner()
            .withBean(TenantDeploymentProperties.class, () -> deployment)
            .withBean(EnabledTenantLookup.class, () -> tenants)
            .withBean(LicenseQuotaService.class, () -> license)
            .withUserConfiguration(CommunityResourceCreationQuota.class);
        runner = runner.withInitializer(ctx -> ((GenericApplicationContext) ctx).setResourceLoader(new DefaultResourceLoader() {
            @Override
            public Resource getResource(String path) {
                if (!path.equals("classpath:META-INF/customreport/community-channel")) {
                    return super.getResource(path);
                }
                return community
                    ? new ByteArrayResource(new byte[0])
                    : new org.springframework.core.io.FileSystemResource("/nonexistent-community-marker");
            }
        }));
        return runner;
    }

    @Test
    void communityConfigurationDefaultsToSingleTenantMode() throws Exception {
        var path = Path.of("src/community/resources/application-community.yml");
        var text = Files.readString(path);
        assertThat(text).contains("mode: SINGLE");
        assertThat(text).contains("default-code: default");
    }

    @Test
    void isNotRegisteredInTheOrdinarySingleTenantBuild() {
        deployment.setMode(TenantDeploymentMode.SINGLE);
        context(false).run(ctx -> assertThat(ctx).doesNotHaveBean(ResourceCreationQuota.class));
    }

    @Test
    void refusesPlatformModeInTheCommunityBuild() {
        deployment.setMode(TenantDeploymentMode.PLATFORM);
        context(true).run(ctx -> assertThat(ctx).hasFailed()
            .getFailure().hasRootCauseMessage("社区版必须使用 SINGLE 租户部署模式"));
    }

    @Test
    void appliesOnlyDeploymentCapacityToTheNonPlatformDefaultTenant() {
        bindDefaultTenant();
        var full = new BizException(409, "容量不足");
        doThrow(full).when(license).assertCanAddUser();
        doThrow(full).when(license).assertCanAddDatasource();
        context(true).run(ctx -> {
            var quota = ctx.getBean(ResourceCreationQuota.class);
            try (var ignored = TenantContext.open(37L, "sample")) {
                assertThatThrownBy(quota::assertCanAddUser).isSameAs(full);
                assertThatThrownBy(quota::assertCanAddDatasource).isSameAs(full);
                quota.assertCanAddReport();
                quota.assertCanAddDashboard();
            }
            verify(license).assertCanAddUser();
            verify(license).assertCanAddDatasource();
            verifyNoMoreInteractions(license);
        });
    }

    @Test
    void refusesAllFourResourceCreationsOutsideTheBoundTenant() {
        bindDefaultTenant();
        context(true).run(ctx -> {
            var quota = ctx.getBean(ResourceCreationQuota.class);
            try (var ignored = TenantContext.open(38L, "other")) {
                assertThatThrownBy(quota::assertCanAddUser)
                    .isInstanceOfSatisfying(BizException.class, ex -> assertThat(ex.getCode()).isEqualTo(403));
                assertThatThrownBy(quota::assertCanAddDatasource)
                    .isInstanceOfSatisfying(BizException.class, ex -> assertThat(ex.getCode()).isEqualTo(403));
                assertThatThrownBy(quota::assertCanAddReport)
                    .isInstanceOfSatisfying(BizException.class, ex -> assertThat(ex.getCode()).isEqualTo(403));
                assertThatThrownBy(quota::assertCanAddDashboard)
                    .isInstanceOfSatisfying(BizException.class, ex -> assertThat(ex.getCode()).isEqualTo(403));
            }
            verifyNoInteractions(license);
        });
    }

    private void bindDefaultTenant() {
        deployment.setMode(TenantDeploymentMode.SINGLE);
        deployment.setDefaultCode("sample");
        var tenant = new TenantDescriptor(37L, "sample");
        when(tenants.requireEnabled("sample")).thenReturn(tenant);
    }
}
