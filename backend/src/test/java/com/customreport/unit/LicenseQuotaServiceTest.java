/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.unit;

import com.customreport.common.BizException;
import com.customreport.common.contract.DatasourceRuntimeStore;
import com.customreport.module.license.LicensePayload;
import com.customreport.module.license.LicenseQuotaService;
import com.customreport.module.license.LicenseService;
import com.customreport.module.license.LicenseUsage;
import com.customreport.module.license.mapper.LicenseQuotaMapper;
import com.customreport.module.user.mapper.SysUserMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("商业授权配额")
class LicenseQuotaServiceTest {

    private static final String USERS = "users";
    private static final String DATASOURCES = "datasources";

    private LicenseService licenseService;
    private LicenseQuotaMapper quotaMapper;
    private SysUserMapper userMapper;
    private DatasourceRuntimeStore datasourceStore;
    private LicenseQuotaService service;

    @BeforeEach
    void setUp() {
        licenseService = mock(LicenseService.class);
        quotaMapper = mock(LicenseQuotaMapper.class);
        userMapper = mock(SysUserMapper.class);
        datasourceStore = mock(DatasourceRuntimeStore.class);
        service = new LicenseQuotaService(licenseService, quotaMapper, userMapper,
            datasourceStore);
        when(licenseService.isValid()).thenReturn(true);
        when(quotaMapper.lock(any())).thenReturn("locked");
    }

    @Test
    @DisplayName("数据源未达上限时允许创建并获取跨实例锁")
    void shouldAllowDatasourceBelowLimit() {
        license(USERS, 10, DATASOURCES, 3);
        when(datasourceStore.countAllTenants()).thenReturn(2L);
        when(userMapper.countAllTenants()).thenReturn(1L);

        service.assertCanAddDatasource();

        verify(quotaMapper).lock(DATASOURCES);
    }

    @Test
    @DisplayName("数据源达到上限时以 409 拒绝")
    void shouldRejectDatasourceAtLimit() {
        license(USERS, 10, DATASOURCES, 3);
        when(datasourceStore.countAllTenants()).thenReturn(3L);

        assertThatThrownBy(service::assertCanAddDatasource)
            .isInstanceOf(BizException.class)
            .satisfies(e -> assertThat(((BizException) e).getCode()).isEqualTo(409))
            .hasMessageContaining("商业授权上限 3");
    }

    @Test
    @DisplayName("用户达到上限时以 409 拒绝")
    void shouldRejectUserAtLimit() {
        license(USERS, 5, DATASOURCES, 10);
        when(userMapper.countAllTenants()).thenReturn(5L);

        assertThatThrownBy(service::assertCanAddUser)
            .isInstanceOf(BizException.class)
            .satisfies(e -> assertThat(((BizException) e).getCode()).isEqualTo(409))
            .hasMessageContaining("用户数量已达到商业授权上限 5");
    }

    @Test
    @DisplayName("-1 表示不限，不获取配额锁")
    void shouldNotLockWhenUnlimited() {
        license(USERS, -1, DATASOURCES, -1);

        service.assertCanAddDatasource();
        service.assertCanAddUser();

        verify(quotaMapper, never()).lock(any());
        verify(datasourceStore, never()).countAllTenants();
        verify(userMapper, never()).countAllTenants();
    }

    @Test
    @DisplayName("无商业授权时不额外限制用户和数据源")
    void shouldAllowResourcesWithoutCommercialLicense() {
        when(licenseService.getQuotaPayload()).thenReturn(null);
        when(licenseService.isValid()).thenReturn(false);

        service.assertCanAddDatasource();
        service.assertCanAddUser();

        verify(quotaMapper, never()).lock(any());
        assertThat(service.usage().maxUsers()).isEqualTo(-1);
        assertThat(service.usage().maxDatasources()).isEqualTo(-1);
    }

    @Test
    @DisplayName("许可证过期后仍保留最近一次可信的有限容量")
    void shouldKeepTrustedCapacityWhenLicenseIsExpired() {
        LicensePayload trusted = new LicensePayload();
        trusted.setMaxUsers(3);
        trusted.setMaxDatasources(2);
        when(licenseService.isValid()).thenReturn(false);
        when(licenseService.getQuotaPayload()).thenReturn(trusted);
        when(userMapper.countAllTenants()).thenReturn(3L);

        assertThatThrownBy(service::assertCanAddUser)
            .isInstanceOf(BizException.class)
            .hasMessageContaining("商业授权上限 3");
        assertThat(service.usage().maxUsers()).isEqualTo(3);
        assertThat(service.usage().maxDatasources()).isEqualTo(2);
    }

    @Test
    @DisplayName("旧版授权未声明配额时按不限处理")
    void shouldTreatMissingQuotaAsUnlimitedForLegacyLicense() {
        LicensePayload payload = new LicensePayload();
        when(licenseService.getQuotaPayload()).thenReturn(payload);

        service.assertCanAddDatasource();
        service.assertCanAddUser();

        verify(quotaMapper, never()).lock(any());
        assertThat(service.usage().maxUsers()).isEqualTo(-1);
        assertThat(service.usage().maxDatasources()).isEqualTo(-1);
    }

    @Test
    @DisplayName("显式 0 配额禁止新增资源")
    void shouldRejectWhenExplicitQuotaIsZero() {
        license(USERS, 0, DATASOURCES, 0);

        assertThatThrownBy(service::assertCanAddDatasource)
            .isInstanceOf(BizException.class)
            .hasMessageContaining("商业授权上限 0");
        assertThatThrownBy(service::assertCanAddUser)
            .isInstanceOf(BizException.class)
            .hasMessageContaining("商业授权上限 0");
    }

    @Test
    @DisplayName("使用量统计全部现存资源，停用记录仍占配额")
    void shouldReportAllResources() {
        license(USERS, 10, DATASOURCES, 4);
        when(userMapper.countAllTenants()).thenReturn(7L);
        when(datasourceStore.countAllTenants()).thenReturn(3L);

        LicenseUsage usage = service.usage();

        assertThat(usage.usersUsed()).isEqualTo(7);
        assertThat(usage.maxUsers()).isEqualTo(10);
        assertThat(usage.datasourcesUsed()).isEqualTo(3);
        assertThat(usage.maxDatasources()).isEqualTo(4);
        verify(userMapper).countAllTenants();
        verify(datasourceStore).countAllTenants();
    }

    @Test
    @DisplayName("配额锁缺失时拒绝创建，不跳过并发保护")
    void shouldFailClosedWhenLockMissing() {
        license(USERS, 10, DATASOURCES, 3);
        when(quotaMapper.lock(DATASOURCES)).thenReturn(null);

        assertThatThrownBy(service::assertCanAddDatasource)
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("授权配额锁缺失");
    }

    private void license(String usersKey, int users, String datasourcesKey, int datasources) {
        assertThat(usersKey).isEqualTo(USERS);
        assertThat(datasourcesKey).isEqualTo(DATASOURCES);
        LicensePayload payload = new LicensePayload();
        payload.setMaxUsers(users);
        payload.setMaxDatasources(datasources);
        when(licenseService.getQuotaPayload()).thenReturn(payload);
    }
}
