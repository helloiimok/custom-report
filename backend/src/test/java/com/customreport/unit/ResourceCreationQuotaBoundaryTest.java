/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.unit;

import com.customreport.common.contract.ResourceCreationQuota;
import com.customreport.common.BizException;
import com.customreport.common.CryptoUtil;
import com.customreport.module.dashboard.dto.DashboardSaveRequest;
import com.customreport.module.dashboard.entity.ReportDashboard;
import com.customreport.module.dashboard.mapper.ReportDashboardFilterMapper;
import com.customreport.module.dashboard.mapper.ReportDashboardMapper;
import com.customreport.module.dashboard.mapper.ReportDashboardWidgetMapper;
import com.customreport.module.dashboard.service.DashboardService;
import com.customreport.module.datasource.DatasourceService;
import com.customreport.module.datasource.dto.DatasourceRequest;
import com.customreport.module.datasource.mapper.DatasourceMapper;
import com.customreport.module.permission.service.PermissionService;
import com.customreport.module.report.ReportService;
import com.customreport.module.report.dto.ReportExportDefinition;
import com.customreport.module.report.dto.ReportRequest;
import com.customreport.module.report.entity.ReportDefinition;
import com.customreport.module.report.mapper.ReportDefinitionMapper;
import com.customreport.module.report.mapper.ReportParamMapper;
import com.customreport.common.contract.ReportMaskingService;
import com.customreport.module.user.dto.UserCreateRequest;
import com.customreport.module.user.entity.SysDepartment;
import com.customreport.module.user.entity.SysUser;
import com.customreport.module.user.mapper.SysDepartmentMapper;
import com.customreport.module.user.mapper.SysUserMapper;
import com.customreport.module.user.service.TemporaryPasswordGenerator;
import com.customreport.module.user.service.UserAdminService;
import com.customreport.module.user.service.UserDirectoryService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ResourceCreationQuotaBoundaryTest {
    private final BizException denied = new BizException(409, "配额不足");

    @Mock private ResourceCreationQuota quota;
    @Mock private CryptoUtil crypto;
    @Mock private DatasourceMapper datasourceMapper;
    @Mock private ReportDefinitionMapper definitions;
    @Mock private ReportParamMapper params;
    @Mock private ReportMaskingService masks;
    @Mock private ReportDashboardMapper dashboards;
    @Mock private ReportDashboardWidgetMapper widgets;
    @Mock private ReportDashboardFilterMapper filters;
    @Mock private PermissionService permissions;
    @Mock private SysUserMapper users;
    @Mock private SysDepartmentMapper departments;
    @Mock private TemporaryPasswordGenerator passwordGenerator;
    @Mock private PasswordEncoder passwordEncoder;
    @InjectMocks private DatasourceService datasourceService;
    @InjectMocks private ReportService reportService;
    @InjectMocks private DashboardService dashboardService;
    @InjectMocks private UserAdminService userAdminService;
    @InjectMocks private UserDirectoryService userDirectoryService;

    @Test
    void rejectsDatasourceCreationBeforeEncryptionOrInsert() {
        doThrow(denied).when(quota).assertCanAddDatasource();

        assertThatThrownBy(() -> datasourceService.create(new DatasourceRequest())).isSameAs(denied);
        verifyNoInteractions(crypto, datasourceMapper);
    }

    @Test
    void rejectsReportCreationBeforeWritingDefinitionOrParameters() {
        doThrow(denied).when(quota).assertCanAddReport();
        var request = new ReportRequest();
        request.setDatasetId(12L);

        assertThatThrownBy(() -> reportService.create(request)).isSameAs(denied);
        verifyNoInteractions(definitions, params, masks);
    }

    @Test
    void checksQuotaAfterImportLookupAndBeforeWritingNewReport() {
        doThrow(denied).when(quota).assertCanAddReport();

        assertThatThrownBy(() -> reportService.importDefinition(reportDefinition())).isSameAs(denied);
        var order = inOrder(definitions, quota);
        order.verify(definitions).selectByCode("sample");
        order.verify(quota).assertCanAddReport();
        verifyNoMoreInteractions(definitions);
        verifyNoInteractions(params, masks);
    }

    @Test
    void overwritesExistingReportWithoutRequestingCreationQuota() {
        var existing = new ReportDefinition();
        existing.setId(23L);
        when(definitions.selectByCode("sample")).thenReturn(existing);

        assertThat(reportService.importDefinition(reportDefinition())).containsEntry("action", "updated");
        verify(definitions).updateById(existing);
        verifyNoInteractions(quota);
    }

    @Test
    void rejectsDashboardCreationBeforeWritingDashboardOrChildren() {
        doThrow(denied).when(quota).assertCanAddDashboard();
        var request = new DashboardSaveRequest();
        request.setName("样例");
        request.setCode("sample");

        assertThatThrownBy(() -> dashboardService.create(request)).isSameAs(denied);
        verifyNoInteractions(dashboards, widgets, filters);
    }

    @Test
    void checksDashboardCopyQuotaAfterSourcePermissionAndReferenceChecks() {
        doThrow(denied).when(quota).assertCanAddDashboard();
        when(dashboards.selectById(23L)).thenReturn(new ReportDashboard());
        when(permissions.isSuperAdmin()).thenReturn(true);

        assertThatThrownBy(() -> dashboardService.copy(23L, null)).isSameAs(denied);
        var order = inOrder(dashboards, permissions, widgets, quota);
        order.verify(dashboards).selectById(23L);
        order.verify(permissions).isSuperAdmin();
        order.verify(widgets).selectByDashboardId(23L);
        order.verify(quota).assertCanAddDashboard();
        verifyNoMoreInteractions(dashboards, widgets);
        verifyNoInteractions(filters);
    }

    @Test
    void checksUserCreationQuotaAfterDepartmentValidationAndBeforeGeneratingPassword() {
        doThrow(denied).when(quota).assertCanAddUser();
        when(departments.selectById(23L)).thenReturn(new SysDepartment());
        var request = new UserCreateRequest();
        request.setUsername("sample");
        request.setDeptId(23L);
        request.setStatus(1);

        assertThatThrownBy(() -> userAdminService.create(request)).isSameAs(denied);
        var order = inOrder(users, departments, quota);
        order.verify(users).countByUsernameIgnoreCase("sample");
        order.verify(departments).selectById(23L);
        order.verify(quota).assertCanAddUser();
        verify(users, never()).insert(any(SysUser.class));
        verifyNoInteractions(passwordGenerator, passwordEncoder);
    }

    @Test
    void checksInactiveScimUserQuotaAfterUniquenessChecksAndBeforeInsert() {
        doThrow(denied).when(quota).assertCanAddUser();

        assertThatThrownBy(() -> userDirectoryService.createScimUser(23L, "external", "sample",
                null, null, null, false)).isSameAs(denied);
        var order = inOrder(users, quota);
        order.verify(users).countByUsernameIgnoreCase("sample");
        order.verify(users).countByScimExternalId(23L, "external", null);
        order.verify(quota).assertCanAddUser();
        verify(users, never()).insert(any(SysUser.class));
        verifyNoInteractions(passwordEncoder);
    }

    private static ReportExportDefinition reportDefinition() {
        var definition = new ReportExportDefinition();
        definition.setName("样例");
        definition.setCode("sample");
        return definition;
    }
}
