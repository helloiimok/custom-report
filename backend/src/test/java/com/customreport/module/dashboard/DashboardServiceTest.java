/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.dashboard;

import com.customreport.common.contract.ResourceCreationQuota;
import com.customreport.common.BizException;
import com.customreport.module.chart.mapper.ReportChartConfigMapper;
import com.customreport.module.dashboard.dto.DashboardSaveRequest;
import com.customreport.module.dashboard.dto.DashboardShareRequest;
import com.customreport.module.dashboard.dto.DashboardShareVO;
import com.customreport.module.dashboard.dto.DashboardWidgetRequest;
import com.customreport.module.dashboard.entity.DashboardShare;
import com.customreport.module.dashboard.entity.ReportDashboard;
import com.customreport.module.dashboard.entity.ReportDashboardWidget;
import com.customreport.module.dashboard.mapper.DashboardShareMapper;
import com.customreport.module.dashboard.mapper.ReportDashboardFilterMapper;
import com.customreport.module.dashboard.mapper.ReportDashboardMapper;
import com.customreport.module.dashboard.mapper.ReportDashboardWidgetMapper;
import com.customreport.module.dashboard.service.DashboardService;
import com.customreport.module.permission.service.PermissionService;
import com.customreport.module.report.ReportService;
import com.customreport.module.user.entity.SysRole;
import com.customreport.module.user.entity.SysUser;
import com.customreport.module.user.mapper.SysRoleMapper;
import com.customreport.module.user.mapper.SysUserMapper;
import com.customreport.module.user.mapper.SysUserRoleMapper;
import com.customreport.security.LoginUser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DashboardServiceTest {

    @Mock
    private ReportDashboardMapper dashboardMapper;
    @Mock
    private ReportDashboardWidgetMapper widgetMapper;
    @Mock
    private ReportDashboardFilterMapper filterMapper;
    @Mock
    private ReportChartConfigMapper chartConfigMapper;
    @Mock
    private PermissionService permissionService;
    @Mock
    private ReportService reportService;
    @Mock
    private DashboardShareMapper shareMapper;
    @Mock
    private SysUserMapper sysUserMapper;
    @Mock
    private SysRoleMapper sysRoleMapper;
    @Mock
    private SysUserRoleMapper sysUserRoleMapper;
    @Mock
    private ResourceCreationQuota tenantQuotaService;

    private DashboardService service;

    @BeforeEach
    void setUp() {
        service = new DashboardService(dashboardMapper, widgetMapper, filterMapper,
            chartConfigMapper, permissionService, reportService,
            shareMapper, sysUserMapper, sysRoleMapper, sysUserRoleMapper,
            tenantQuotaService);
        mockLogin(42L);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void createUsesCurrentUserAndValidatesReferencedReport() {
        DashboardSaveRequest request = new DashboardSaveRequest();
        request.setName("销售看板");
        request.setCode("SALES_DASHBOARD");
        DashboardWidgetRequest widget = new DashboardWidgetRequest();
        widget.setWidgetType("bar");
        widget.setReportId(7L);
        widget.setGridW(6);
        request.setWidgets(List.of(widget));

        when(dashboardMapper.selectByCode("SALES_DASHBOARD")).thenReturn(null);
        doAnswer(invocation -> {
            ReportDashboard dashboard = invocation.getArgument(0);
            dashboard.setId(100L);
            return 1;
        }).when(dashboardMapper).insert(any(ReportDashboard.class));
        when(reportService.get(7L)).thenReturn(null);

        Long id = service.create(request);

        assertThat(id).isEqualTo(100L);
        ArgumentCaptor<ReportDashboard> dashboardCaptor = ArgumentCaptor.forClass(ReportDashboard.class);
        verify(dashboardMapper).insert(dashboardCaptor.capture());
        assertThat(dashboardCaptor.getValue().getOwnerId()).isEqualTo(42L);
        ArgumentCaptor<ReportDashboardWidget> widgetCaptor = ArgumentCaptor.forClass(ReportDashboardWidget.class);
        verify(widgetMapper).insert(widgetCaptor.capture());
        assertThat(widgetCaptor.getValue().getReportId()).isEqualTo(7L);
        verify(reportService).get(7L);
    }

    @Test
    void updateRejectsNonOwner() {
        when(permissionService.isSuperAdmin()).thenReturn(false);
        ReportDashboard dashboard = dashboard(100L, 99L);
        when(dashboardMapper.selectById(100L)).thenReturn(dashboard);

        DashboardSaveRequest request = new DashboardSaveRequest();
        request.setName("修改");
        request.setCode("DASHBOARD_100");

        assertThatThrownBy(() -> service.update(100L, request))
            .isInstanceOf(BizException.class)
            .hasMessageContaining("所有者");
        verify(dashboardMapper, never()).updateById(any(ReportDashboard.class));
    }

    @Test
    void rejectsUnsupportedStatusBeforeWriting() {
        DashboardSaveRequest request = new DashboardSaveRequest();
        request.setName("状态测试");
        request.setCode("STATUS_TEST");
        request.setStatus(2);

        assertThatThrownBy(() -> service.create(request))
            .isInstanceOf(BizException.class)
            .hasMessageContaining("status");
        verify(dashboardMapper, never()).insert(any(ReportDashboard.class));
    }

    @Test
    void detailRejectsDashboardWhenReferencedReportIsNotVisible() {
        when(permissionService.isSuperAdmin()).thenReturn(false);
        ReportDashboard dashboard = dashboard(100L, 42L);
        ReportDashboardWidget widget = new ReportDashboardWidget();
        widget.setDashboardId(100L);
        widget.setReportId(9L);
        widget.setWidgetType("table");
        when(dashboardMapper.selectById(100L)).thenReturn(dashboard);
        when(widgetMapper.selectByDashboardId(100L)).thenReturn(List.of(widget));
        when(reportService.get(9L)).thenThrow(new BizException(403, "无权限访问报表"));

        assertThatThrownBy(() -> service.get(100L))
            .isInstanceOf(BizException.class)
            .hasMessageContaining("无权限访问报表");
    }

    @Test
    void shareToUserSuccessfully() {
        when(permissionService.isSuperAdmin()).thenReturn(false);
        ReportDashboard dashboard = dashboard(100L, 42L);
        when(dashboardMapper.selectById(100L)).thenReturn(dashboard);
        doAnswer(invocation -> {
            DashboardShare ds = invocation.getArgument(0);
            ds.setId(200L);
            return 1;
        }).when(shareMapper).insert(any(DashboardShare.class));

        DashboardShareRequest request = new DashboardShareRequest();
        request.setShareType("user");
        request.setShareToId(55L);
        service.share(100L, request);

        ArgumentCaptor<DashboardShare> captor = ArgumentCaptor.forClass(DashboardShare.class);
        verify(shareMapper).insert(captor.capture());
        DashboardShare saved = captor.getValue();
        assertThat(saved.getDashboardId()).isEqualTo(100L);
        assertThat(saved.getShareType()).isEqualTo("user");
        assertThat(saved.getShareToId()).isEqualTo(55L);
        assertThat(saved.getPermission()).isEqualTo("view");
    }

    @Test
    void shareToRoleSuccessfully() {
        when(permissionService.isSuperAdmin()).thenReturn(false);
        when(dashboardMapper.selectById(100L)).thenReturn(dashboard(100L, 42L));

        DashboardShareRequest request = new DashboardShareRequest();
        request.setShareType("role");
        request.setShareToId(10L);
        service.share(100L, request);

        ArgumentCaptor<DashboardShare> captor = ArgumentCaptor.forClass(DashboardShare.class);
        verify(shareMapper).insert(captor.capture());
        assertThat(captor.getValue().getShareType()).isEqualTo("role");
        assertThat(captor.getValue().getShareToId()).isEqualTo(10L);
    }

    @Test
    void shareRejectsNonOwner() {
        when(permissionService.isSuperAdmin()).thenReturn(false);
        when(dashboardMapper.selectById(100L)).thenReturn(dashboard(100L, 99L));

        DashboardShareRequest request = new DashboardShareRequest();
        request.setShareType("user");
        request.setShareToId(55L);

        assertThatThrownBy(() -> service.share(100L, request))
            .isInstanceOf(BizException.class)
            .hasMessageContaining("所有者");
        verify(shareMapper, never()).insert(any());
    }

    @Test
    void shareRejectsInvalidShareType() {
        when(permissionService.isSuperAdmin()).thenReturn(false);
        when(dashboardMapper.selectById(100L)).thenReturn(dashboard(100L, 42L));

        DashboardShareRequest request = new DashboardShareRequest();
        request.setShareType("invalid");
        request.setShareToId(55L);

        assertThatThrownBy(() -> service.share(100L, request))
            .isInstanceOf(BizException.class)
            .hasMessageContaining("shareType");
        verify(shareMapper, never()).insert(any());
    }

    @Test
    void shareRejectsNullShareToId() {
        when(permissionService.isSuperAdmin()).thenReturn(false);
        when(dashboardMapper.selectById(100L)).thenReturn(dashboard(100L, 42L));

        DashboardShareRequest request = new DashboardShareRequest();
        request.setShareType("user");

        assertThatThrownBy(() -> service.share(100L, request))
            .isInstanceOf(BizException.class)
            .hasMessageContaining("shareToId");
        verify(shareMapper, never()).insert(any());
    }

    @Test
    void revokeShareSuccessfully() {
        when(permissionService.isSuperAdmin()).thenReturn(false);
        when(dashboardMapper.selectById(100L)).thenReturn(dashboard(100L, 42L));
        when(shareMapper.deleteByDashboardAndId(100L, 200L)).thenReturn(1);

        service.revokeShare(100L, 200L);

        verify(shareMapper).deleteByDashboardAndId(100L, 200L);
    }

    @Test
    void revokeShareThrowsWhenNotFound() {
        when(permissionService.isSuperAdmin()).thenReturn(false);
        when(dashboardMapper.selectById(100L)).thenReturn(dashboard(100L, 42L));
        when(shareMapper.deleteByDashboardAndId(100L, 999L)).thenReturn(0);

        assertThatThrownBy(() -> service.revokeShare(100L, 999L))
            .isInstanceOf(BizException.class)
            .hasMessageContaining("分享记录不存在");
    }

    @Test
    void listSharesReturnsUserDisplayNames() {
        when(permissionService.isSuperAdmin()).thenReturn(false);
        when(dashboardMapper.selectById(100L)).thenReturn(dashboard(100L, 42L));

        DashboardShare userShare = new DashboardShare();
        userShare.setId(200L);
        userShare.setDashboardId(100L);
        userShare.setShareType("user");
        userShare.setShareToId(55L);
        userShare.setPermission("view");
        userShare.setCreatedAt(LocalDateTime.of(2026, 7, 12, 10, 0));

        when(shareMapper.selectByDashboardId(100L)).thenReturn(List.of(userShare));
        SysUser targetUser = new SysUser();
        targetUser.setId(55L);
        targetUser.setUsername("zhangsan");
        targetUser.setRealName("张三");
        when(sysUserMapper.selectById(55L)).thenReturn(targetUser);

        List<DashboardShareVO> result = service.listShares(100L);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).getShareToName()).isEqualTo("张三 (zhangsan)");
        assertThat(result.get(0).getPermission()).isEqualTo("view");
        assertThat(result.get(0).getShareType()).isEqualTo("user");
    }

    @Test
    void listSharesReturnsRoleDisplayNames() {
        when(permissionService.isSuperAdmin()).thenReturn(false);
        when(dashboardMapper.selectById(100L)).thenReturn(dashboard(100L, 42L));

        DashboardShare roleShare = new DashboardShare();
        roleShare.setId(201L);
        roleShare.setDashboardId(100L);
        roleShare.setShareType("role");
        roleShare.setShareToId(10L);
        roleShare.setPermission("view");
        roleShare.setCreatedAt(LocalDateTime.of(2026, 7, 12, 10, 0));

        when(shareMapper.selectByDashboardId(100L)).thenReturn(List.of(roleShare));
        SysRole role = new SysRole();
        role.setId(10L);
        role.setName("超级管理员");
        role.setCode("SUPER_ADMIN");
        when(sysRoleMapper.selectById(10L)).thenReturn(role);

        List<DashboardShareVO> result = service.listShares(100L);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).getShareToName()).isEqualTo("超级管理员 (SUPER_ADMIN)");
        assertThat(result.get(0).getShareType()).isEqualTo("role");
    }

    @Test
    void listSharesRequiresViewPermission() {
        when(permissionService.isSuperAdmin()).thenReturn(false);
        when(dashboardMapper.selectById(100L)).thenReturn(dashboard(100L, 99L));

        assertThatThrownBy(() -> service.listShares(100L))
            .isInstanceOf(BizException.class)
            .hasMessageContaining("无权查看");
    }

    private ReportDashboard dashboard(Long id, Long ownerId) {
        ReportDashboard dashboard = new ReportDashboard();
        dashboard.setId(id);
        dashboard.setOwnerId(ownerId);
        dashboard.setName("测试看板");
        dashboard.setCode("DASHBOARD_" + id);
        dashboard.setStatus(1);
        dashboard.setVersionNo(1);
        return dashboard;
    }

    private void mockLogin(Long userId) {
        LoginUser user = new LoginUser();
        user.setUserId(userId);
        user.setUsername("tester");
        user.setRoles(List.of("REPORT_USER"));
        user.setEnabled(true);
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(user, null, user.getAuthorities()));
    }
}
