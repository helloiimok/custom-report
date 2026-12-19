/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.dashboard.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.customreport.common.BizException;
import com.customreport.common.PageResult;
import com.customreport.common.contract.ResourceCreationQuota;
import com.customreport.module.chart.entity.ReportChartConfig;
import com.customreport.module.chart.mapper.ReportChartConfigMapper;
import com.customreport.module.dashboard.dto.DashboardCopyRequest;
import com.customreport.module.dashboard.dto.DashboardFilterRequest;
import com.customreport.module.dashboard.dto.DashboardFilterVO;
import com.customreport.module.dashboard.dto.DashboardSaveRequest;
import com.customreport.module.dashboard.dto.DashboardShareRequest;
import com.customreport.module.dashboard.dto.DashboardShareVO;
import com.customreport.module.dashboard.dto.DashboardVO;
import com.customreport.module.dashboard.dto.DashboardWidgetRequest;
import com.customreport.module.dashboard.dto.DashboardWidgetVO;
import com.customreport.module.dashboard.entity.DashboardShare;
import com.customreport.module.dashboard.entity.ReportDashboard;
import com.customreport.module.dashboard.entity.ReportDashboardFilter;
import com.customreport.module.dashboard.entity.ReportDashboardWidget;
import com.customreport.module.dashboard.mapper.DashboardShareMapper;
import com.customreport.module.dashboard.mapper.ReportDashboardFilterMapper;
import com.customreport.module.dashboard.mapper.ReportDashboardMapper;
import com.customreport.module.dashboard.mapper.ReportDashboardWidgetMapper;
import com.customreport.module.permission.service.PermissionService;
import com.customreport.module.report.ReportService;
import com.customreport.module.user.entity.SysRole;
import com.customreport.module.user.entity.SysUser;
import com.customreport.module.user.mapper.SysRoleMapper;
import com.customreport.module.user.mapper.SysUserMapper;
import com.customreport.module.user.mapper.SysUserRoleMapper;
import com.customreport.security.LoginUser;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class DashboardService {

    private static final List<String> WIDGET_TYPES = List.of("table", "metric", "bar", "line", "pie");
    private static final int DEFAULT_GRID_W = 4;
    private static final int DEFAULT_GRID_H = 3;
    private static final int MAX_PAGE_SIZE = 200;
    private static final int MAX_NAME_LENGTH = 100;
    private static final int MAX_CODE_LENGTH = 100;
    private static final int MAX_DESCRIPTION_LENGTH = 500;

    private final ReportDashboardMapper dashboardMapper;
    private final ReportDashboardWidgetMapper widgetMapper;
    private final ReportDashboardFilterMapper filterMapper;
    private final ReportChartConfigMapper chartConfigMapper;
    private final PermissionService permissionService;
    private final ReportService reportService;
    private final DashboardShareMapper shareMapper;
    private final SysUserMapper sysUserMapper;
    private final SysRoleMapper sysRoleMapper;
    private final SysUserRoleMapper sysUserRoleMapper;
    private final ResourceCreationQuota tenantQuotaService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public PageResult<DashboardVO> page(long pageNum, long pageSize, String keyword, Integer status) {
        validatePage(pageNum, pageSize);
        if (status != null && status != 0 && status != 1) {
            throw new BizException(400, "status 只支持 0 或 1");
        }
        Long userId = currentUserId();
        Page<ReportDashboard> page = Page.of(pageNum, pageSize);
        LambdaQueryWrapper<ReportDashboard> query = new LambdaQueryWrapper<>();
        if (!permissionService.isSuperAdmin()) {
            // 本人拥有的 + 分享给我的
            List<Long> sharedIds = shareMapper.selectByUserId(userId).stream()
                .map(DashboardShare::getDashboardId)
                .collect(Collectors.toList());
            // 通过角色分享的
            List<Long> roleSharedIds = shareMapper.selectByUserRoles(userId).stream()
                .map(DashboardShare::getDashboardId)
                .collect(Collectors.toList());
            sharedIds.addAll(roleSharedIds);
            if (sharedIds.isEmpty()) {
                query.eq(ReportDashboard::getOwnerId, userId);
            } else {
                query.and(w -> w.eq(ReportDashboard::getOwnerId, userId)
                    .or().in(ReportDashboard::getId, sharedIds));
            }
        }
        if (keyword != null && !keyword.isBlank()) {
            query.and(w -> w.like(ReportDashboard::getName, keyword)
                .or().like(ReportDashboard::getCode, keyword));
        }
        if (status != null) query.eq(ReportDashboard::getStatus, status);
        query.orderByDesc(ReportDashboard::getUpdatedAt).orderByDesc(ReportDashboard::getId);
        Page<ReportDashboard> result = dashboardMapper.selectPage(page, query);
        List<DashboardVO> records = result.getRecords().stream()
            .map(this::toSummary)
            .toList();
        return new PageResult<>(records, result.getTotal(), pageNum, pageSize);
    }

    public DashboardVO get(Long id) {
        ReportDashboard dashboard = getDashboard(id);
        ensureCanView(dashboard);
        ensureReferencesVisible(id);
        return toDetail(dashboard);
    }

    @Transactional
    public Long create(DashboardSaveRequest request) {
        validateDashboard(request);
        tenantQuotaService.assertCanAddDashboard();
        Long ownerId = currentUserId();
        ensureCodeAvailable(request.getCode(), null);

        LocalDateTime now = LocalDateTime.now();
        ReportDashboard dashboard = new ReportDashboard();
        dashboard.setName(request.getName().trim());
        dashboard.setCode(request.getCode().trim());
        dashboard.setDescription(request.getDescription());
        dashboard.setCategoryId(request.getCategoryId());
        dashboard.setOwnerId(ownerId);
        dashboard.setStatus(request.getStatus() == null ? 1 : request.getStatus());
        dashboard.setVersionNo(1);
        dashboard.setCreatedAt(now);
        dashboard.setUpdatedAt(now);
        dashboardMapper.insert(dashboard);

        saveWidgets(dashboard.getId(), request.getWidgets());
        saveFilters(dashboard.getId(), request.getFilters());
        return dashboard.getId();
    }

    @Transactional
    public void update(Long id, DashboardSaveRequest request) {
        validateDashboard(request);
        ReportDashboard dashboard = getDashboard(id);
        ensureCanManage(dashboard);
        ensureCodeAvailable(request.getCode(), id);

        dashboard.setName(request.getName().trim());
        dashboard.setCode(request.getCode().trim());
        dashboard.setDescription(request.getDescription());
        dashboard.setCategoryId(request.getCategoryId());
        dashboard.setStatus(request.getStatus() == null ? dashboard.getStatus() : request.getStatus());
        dashboard.setVersionNo(dashboard.getVersionNo() == null ? 1 : dashboard.getVersionNo() + 1);
        dashboard.setUpdatedAt(LocalDateTime.now());
        dashboardMapper.updateById(dashboard);

        // Dashboard 更新中的 widgets/filters 是全量替换；未传时保持原配置兼容旧调用方。
        if (request.getWidgets() != null) saveWidgets(id, request.getWidgets());
        if (request.getFilters() != null) saveFilters(id, request.getFilters());
    }

    @Transactional
    public void delete(Long id) {
        ReportDashboard dashboard = getDashboard(id);
        ensureCanManage(dashboard);
        dashboardMapper.deleteById(id);
    }

    @Transactional
    public Long copy(Long id, DashboardCopyRequest request) {
        ReportDashboard source = getDashboard(id);
        ensureCanManage(source);
        ensureReferencesVisible(id);
        tenantQuotaService.assertCanAddDashboard();

        String name = request == null || request.getName() == null || request.getName().isBlank()
            ? source.getName() + " - 副本" : request.getName().trim();
        String code = request == null || request.getCode() == null || request.getCode().isBlank()
            ? generateCopyCode(source.getCode()) : request.getCode().trim();
        if (name.isBlank() || code.isBlank()) throw new BizException("复制后的名称和编码不能为空");
        ensureCodeAvailable(code, null);

        LocalDateTime now = LocalDateTime.now();
        ReportDashboard target = new ReportDashboard();
        target.setName(name);
        target.setCode(code);
        target.setDescription(source.getDescription());
        target.setOwnerId(currentUserId());
        target.setCategoryId(source.getCategoryId());
        target.setStatus(source.getStatus());
        target.setVersionNo(1);
        target.setCreatedAt(now);
        target.setUpdatedAt(now);
        dashboardMapper.insert(target);

        List<ReportDashboardWidget> widgets = widgetMapper.selectByDashboardId(id);
        for (ReportDashboardWidget sourceWidget : widgets) {
            ReportDashboardWidget targetWidget = copyWidget(sourceWidget, target.getId(), now);
            widgetMapper.insert(targetWidget);
        }
        List<ReportDashboardFilter> filters = filterMapper.selectByDashboardId(id);
        for (ReportDashboardFilter sourceFilter : filters) {
            ReportDashboardFilter targetFilter = copyFilter(sourceFilter, target.getId(), now);
            filterMapper.insert(targetFilter);
        }
        return target.getId();
    }

    @Transactional
    public void replaceWidgets(Long dashboardId, List<DashboardWidgetRequest> requests) {
        ReportDashboard dashboard = getDashboard(dashboardId);
        ensureCanManage(dashboard);
        saveWidgets(dashboardId, requests);
        touch(dashboard);
    }

    @Transactional
    public void replaceFilters(Long dashboardId, List<DashboardFilterRequest> requests) {
        ReportDashboard dashboard = getDashboard(dashboardId);
        ensureCanManage(dashboard);
        saveFilters(dashboardId, requests);
        touch(dashboard);
    }

    private void saveWidgets(Long dashboardId, List<DashboardWidgetRequest> requests) {
        List<DashboardWidgetRequest> items = requests == null ? List.of() : requests;
        // 先完整校验引用，再删除旧配置，避免非法请求清空已有 Dashboard。
        List<Long> reportIds = new ArrayList<>(items.size());
        for (int i = 0; i < items.size(); i++) {
            DashboardWidgetRequest request = items.get(i);
            validateWidget(request, i);
            reportIds.add(resolveAndCheckReport(request));
        }

        widgetMapper.deleteByDashboardId(dashboardId);
        LocalDateTime now = LocalDateTime.now();
        for (int i = 0; i < items.size(); i++) {
            DashboardWidgetRequest request = items.get(i);
            Long reportId = reportIds.get(i);
            ReportDashboardWidget widget = new ReportDashboardWidget();
            widget.setDashboardId(dashboardId);
            widget.setWidgetType(normalizeWidgetType(request.getWidgetType()));
            widget.setReportId(reportId);
            widget.setChartConfigId(request.getChartConfigId());
            widget.setTitle(request.getTitle());
            widget.setGridX(defaultInt(request.getGridX(), 0));
            widget.setGridY(defaultInt(request.getGridY(), 0));
            widget.setGridW(defaultInt(request.getGridW(), DEFAULT_GRID_W));
            widget.setGridH(defaultInt(request.getGridH(), DEFAULT_GRID_H));
            widget.setSortOrder(defaultInt(request.getSortOrder(), i));
            widget.setConfigJson(normalizeJson(request.getConfigJson()));
            widget.setCreatedAt(now);
            widget.setUpdatedAt(now);
            widgetMapper.insert(widget);
        }
    }

    private void saveFilters(Long dashboardId, List<DashboardFilterRequest> requests) {
        List<DashboardFilterRequest> items = requests == null ? List.of() : requests;
        for (int i = 0; i < items.size(); i++) validateFilter(items.get(i), i);

        filterMapper.deleteByDashboardId(dashboardId);
        LocalDateTime now = LocalDateTime.now();
        for (int i = 0; i < items.size(); i++) {
            DashboardFilterRequest request = items.get(i);
            ReportDashboardFilter filter = new ReportDashboardFilter();
            filter.setDashboardId(dashboardId);
            filter.setFieldName(request.getFieldName().trim());
            filter.setFilterType(request.getFilterType().trim());
            filter.setDefaultValue(normalizeJson(request.getDefaultValue()));
            filter.setRequired(Boolean.TRUE.equals(request.getRequired()));
            filter.setConfigJson(normalizeJson(request.getConfigJson()));
            filter.setSortOrder(i);
            filter.setCreatedAt(now);
            filter.setUpdatedAt(now);
            filterMapper.insert(filter);
        }
    }

    private Long resolveAndCheckReport(DashboardWidgetRequest request) {
        ReportChartConfig chart = request.getChartConfigId() == null
            ? null : chartConfigMapper.selectById(request.getChartConfigId());
        if (request.getChartConfigId() != null && chart == null) {
            throw new BizException("图表配置不存在: " + request.getChartConfigId());
        }
        Long reportId = request.getReportId();
        if (reportId == null && chart != null) reportId = chart.getReportId();
        if (reportId == null) throw new BizException("widget 必须引用报表或图表配置");
        reportService.get(reportId);
        if (chart != null && !reportId.equals(chart.getReportId())) {
            throw new BizException("图表配置不属于指定报表: " + chart.getId());
        }
        return reportId;
    }

    private void validateWidget(DashboardWidgetRequest request, int index) {
        if (request == null) throw new BizException("第 " + (index + 1) + " 个 widget 不能为空");
        String type = normalizeWidgetType(request.getWidgetType());
        if (!WIDGET_TYPES.contains(type)) {
            throw new BizException("不支持的 widget_type: " + request.getWidgetType());
        }
        int x = defaultInt(request.getGridX(), 0);
        int y = defaultInt(request.getGridY(), 0);
        int w = defaultInt(request.getGridW(), DEFAULT_GRID_W);
        int h = defaultInt(request.getGridH(), DEFAULT_GRID_H);
        if (x < 0 || y < 0 || w < 1 || w > 12 || h < 1) {
            throw new BizException("第 " + (index + 1) + " 个 widget 的网格布局无效");
        }
    }

    private void validateFilter(DashboardFilterRequest request, int index) {
        if (request == null || request.getFieldName() == null || request.getFieldName().isBlank()) {
            throw new BizException("第 " + (index + 1) + " 个 filter 的 field_name 不能为空");
        }
        if (request.getFilterType() == null || request.getFilterType().isBlank()) {
            throw new BizException("第 " + (index + 1) + " 个 filter 的 filter_type 不能为空");
        }
    }

    private void validateDashboard(DashboardSaveRequest request) {
        if (request == null) throw new BizException(400, "Dashboard 请求不能为空");
        if (request.getName() == null || request.getName().isBlank()) {
            throw new BizException(400, "Dashboard 名称不能为空");
        }
        if (request.getCode() == null || request.getCode().isBlank()) {
            throw new BizException(400, "Dashboard 编码不能为空");
        }
        if (request.getName().trim().length() > MAX_NAME_LENGTH) {
            throw new BizException(400, "Dashboard 名称长度不能超过 " + MAX_NAME_LENGTH);
        }
        if (request.getCode().trim().length() > MAX_CODE_LENGTH) {
            throw new BizException(400, "Dashboard 编码长度不能超过 " + MAX_CODE_LENGTH);
        }
        if (request.getDescription() != null && request.getDescription().length() > MAX_DESCRIPTION_LENGTH) {
            throw new BizException(400, "Dashboard 描述长度不能超过 " + MAX_DESCRIPTION_LENGTH);
        }
        if (request.getStatus() != null && request.getStatus() != 0 && request.getStatus() != 1) {
            throw new BizException(400, "status 只支持 0 或 1");
        }
    }

    private void validatePage(long pageNum, long pageSize) {
        if (pageNum < 1) throw new BizException(400, "pageNum 必须大于 0");
        if (pageSize < 1 || pageSize > MAX_PAGE_SIZE) {
            throw new BizException(400, "pageSize 必须在 1 到 " + MAX_PAGE_SIZE + " 之间");
        }
    }

    private ReportDashboard getDashboard(Long id) {
        ReportDashboard dashboard = dashboardMapper.selectById(id);
        if (dashboard == null) throw new BizException("Dashboard 不存在: " + id);
        return dashboard;
    }

    public void ensureCanView(ReportDashboard dashboard) {
        if (permissionService.isSuperAdmin()) return;
        Long userId = currentUserId();
        if (dashboard.getOwnerId() != null && dashboard.getOwnerId().equals(userId)) return;
        // 检查是否有分享权限
        List<DashboardShare> shares = shareMapper.selectByDashboardId(dashboard.getId());
        boolean shared = shares.stream().anyMatch(s ->
            ("user".equals(s.getShareType()) && s.getShareToId().equals(userId))
        );
        if (!shared) {
            // 检查角色分享
            List<Long> roleIds = sysUserRoleMapper.selectByUserId(userId).stream()
                .map(r -> r.getRoleId()).collect(Collectors.toList());
            shared = shares.stream().anyMatch(s ->
                "role".equals(s.getShareType()) && roleIds.contains(s.getShareToId())
            );
        }
        if (!shared) {
            throw new BizException(403, "无权查看此 Dashboard");
        }
    }

    public void ensureCanManage(ReportDashboard dashboard) {
        if (permissionService.isSuperAdmin()) return;
        Long userId = currentUserId();
        if (dashboard.getOwnerId() == null || !dashboard.getOwnerId().equals(userId)) {
            throw new BizException(403, "仅 Dashboard 所有者或 SUPER_ADMIN 可操作");
        }
    }

    private void ensureReferencesVisible(Long dashboardId) {
        for (ReportDashboardWidget widget : widgetMapper.selectByDashboardId(dashboardId)) {
            Long reportId = referencedReportId(widget);
            // 复用现有报表权限校验；这里只取结果做校验，不把报表详情嵌入 Dashboard 响应。
            reportService.get(reportId);
        }
    }

    private Long referencedReportId(ReportDashboardWidget widget) {
        ReportChartConfig chart = widget.getChartConfigId() == null
            ? null : chartConfigMapper.selectById(widget.getChartConfigId());
        if (widget.getChartConfigId() != null && chart == null) {
            throw new BizException(403, "Dashboard 包含无效的图表引用");
        }
        Long reportId = widget.getReportId();
        if (reportId == null && chart != null) reportId = chart.getReportId();
        if (reportId == null) throw new BizException(403, "Dashboard 包含无效的报表引用");
        if (chart != null && !reportId.equals(chart.getReportId())) {
            throw new BizException(403, "Dashboard 包含不一致的报表和图表引用");
        }
        return reportId;
    }

    private void ensureCodeAvailable(String code, Long currentId) {
        ReportDashboard existing = dashboardMapper.selectByCode(code.trim());
        if (existing != null && !existing.getId().equals(currentId)) {
            throw new BizException(409, "Dashboard 编码已存在: " + code);
        }
    }

    private void touch(ReportDashboard dashboard) {
        dashboard.setVersionNo(dashboard.getVersionNo() == null ? 1 : dashboard.getVersionNo() + 1);
        dashboard.setUpdatedAt(LocalDateTime.now());
        dashboardMapper.updateById(dashboard);
    }

    private DashboardVO toSummary(ReportDashboard dashboard) {
        DashboardVO vo = copyDashboard(dashboard);
        vo.setWidgets(null);
        vo.setFilters(null);
        return vo;
    }

    private DashboardVO toDetail(ReportDashboard dashboard) {
        DashboardVO vo = copyDashboard(dashboard);
        vo.setWidgets(widgetMapper.selectByDashboardId(dashboard.getId()).stream().map(this::toWidgetVO).toList());
        vo.setFilters(filterMapper.selectByDashboardId(dashboard.getId()).stream().map(this::toFilterVO).toList());
        return vo;
    }

    private DashboardVO copyDashboard(ReportDashboard dashboard) {
        DashboardVO vo = new DashboardVO();
        vo.setId(dashboard.getId());
        vo.setName(dashboard.getName());
        vo.setCode(dashboard.getCode());
        vo.setDescription(dashboard.getDescription());
        vo.setOwnerId(dashboard.getOwnerId());
        vo.setCategoryId(dashboard.getCategoryId());
        vo.setStatus(dashboard.getStatus());
        vo.setVersionNo(dashboard.getVersionNo());
        vo.setCreatedAt(dashboard.getCreatedAt());
        vo.setUpdatedAt(dashboard.getUpdatedAt());
        return vo;
    }

    private DashboardWidgetVO toWidgetVO(ReportDashboardWidget widget) {
        DashboardWidgetVO vo = new DashboardWidgetVO();
        vo.setId(widget.getId());
        vo.setDashboardId(widget.getDashboardId());
        vo.setWidgetType(widget.getWidgetType());
        vo.setReportId(widget.getReportId());
        vo.setChartConfigId(widget.getChartConfigId());
        vo.setTitle(widget.getTitle());
        vo.setGridX(widget.getGridX());
        vo.setGridY(widget.getGridY());
        vo.setGridW(widget.getGridW());
        vo.setGridH(widget.getGridH());
        vo.setSortOrder(widget.getSortOrder());
        vo.setConfigJson(readJson(widget.getConfigJson()));
        return vo;
    }

    private DashboardFilterVO toFilterVO(ReportDashboardFilter filter) {
        DashboardFilterVO vo = new DashboardFilterVO();
        vo.setId(filter.getId());
        vo.setDashboardId(filter.getDashboardId());
        vo.setFieldName(filter.getFieldName());
        vo.setFilterType(filter.getFilterType());
        vo.setDefaultValue(readJson(filter.getDefaultValue()));
        vo.setRequired(filter.getRequired());
        vo.setConfigJson(readJson(filter.getConfigJson()));
        vo.setSortOrder(filter.getSortOrder());
        return vo;
    }

    private ReportDashboardWidget copyWidget(ReportDashboardWidget source, Long dashboardId, LocalDateTime now) {
        ReportDashboardWidget target = new ReportDashboardWidget();
        target.setDashboardId(dashboardId);
        target.setWidgetType(source.getWidgetType());
        target.setReportId(source.getReportId());
        target.setChartConfigId(source.getChartConfigId());
        target.setTitle(source.getTitle());
        target.setGridX(source.getGridX());
        target.setGridY(source.getGridY());
        target.setGridW(source.getGridW());
        target.setGridH(source.getGridH());
        target.setSortOrder(source.getSortOrder());
        target.setConfigJson(source.getConfigJson());
        target.setCreatedAt(now);
        target.setUpdatedAt(now);
        return target;
    }

    private ReportDashboardFilter copyFilter(ReportDashboardFilter source, Long dashboardId, LocalDateTime now) {
        ReportDashboardFilter target = new ReportDashboardFilter();
        target.setDashboardId(dashboardId);
        target.setFieldName(source.getFieldName());
        target.setFilterType(source.getFilterType());
        target.setDefaultValue(source.getDefaultValue());
        target.setRequired(source.getRequired());
        target.setConfigJson(source.getConfigJson());
        target.setSortOrder(source.getSortOrder());
        target.setCreatedAt(now);
        target.setUpdatedAt(now);
        return target;
    }

    private String generateCopyCode(String sourceCode) {
        String prefix = sourceCode == null || sourceCode.isBlank() ? "DASHBOARD" : sourceCode.trim();
        for (int attempt = 0; attempt < 10; attempt++) {
            String suffix = attempt == 0
                ? "_COPY_" + System.currentTimeMillis()
                : "_COPY_" + System.currentTimeMillis() + "_" + attempt;
            int prefixLength = Math.max(1, MAX_CODE_LENGTH - suffix.length());
            String code = prefix.substring(0, Math.min(prefix.length(), prefixLength)) + suffix;
            if (dashboardMapper.selectByCode(code) == null) return code;
        }
        throw new BizException(409, "无法生成唯一的 Dashboard 编码");
    }

    private String normalizeWidgetType(String type) {
        return type == null ? "" : type.trim().toLowerCase(Locale.ROOT);
    }

    private int defaultInt(Integer value, int defaultValue) {
        return value == null ? defaultValue : value;
    }

    private String normalizeJson(Object value) {
        if (value == null) return null;
        try {
            if (value instanceof String text) {
                // 前端表单未填写时会提交空字符串；JSONB 列应保存 SQL NULL，不能写入非法 JSON。
                if (text.isBlank()) return null;
                try {
                    var tree = objectMapper.readTree(text);
                    return tree == null ? null : tree.toString();
                } catch (Exception ignored) {
                    return objectMapper.writeValueAsString(text);
                }
            }
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            throw new BizException("JSON 配置格式无效");
        }
    }

    private Object readJson(String json) {
        if (json == null || json.isBlank()) return null;
        try {
            return objectMapper.readValue(json, Object.class);
        } catch (Exception e) {
            return json;
        }
    }

    @Transactional
    public void share(Long dashboardId, DashboardShareRequest request) {
        ReportDashboard dashboard = getDashboard(dashboardId);
        ensureCanManage(dashboard);
        if (request.getShareToId() == null) throw new BizException(400, "shareToId 不能为空");
        String type = request.getShareType() == null ? "user" : request.getShareType();
        if (!"user".equals(type) && !"role".equals(type)) {
            throw new BizException(400, "shareType 仅支持 user 或 role");
        }
        DashboardShare share = new DashboardShare();
        share.setDashboardId(dashboardId);
        share.setShareType(type);
        share.setShareToId(request.getShareToId());
        share.setPermission("view");
        share.setCreatedAt(LocalDateTime.now());
        shareMapper.insert(share);
    }

    @Transactional
    public void revokeShare(Long dashboardId, Long shareId) {
        ReportDashboard dashboard = getDashboard(dashboardId);
        ensureCanManage(dashboard);
        int affected = shareMapper.deleteByDashboardAndId(dashboardId, shareId);
        if (affected == 0) throw new BizException(404, "分享记录不存在");
    }

    public List<DashboardShareVO> listShares(Long dashboardId) {
        ReportDashboard dashboard = getDashboard(dashboardId);
        ensureCanView(dashboard);
        List<DashboardShare> shares = shareMapper.selectByDashboardId(dashboardId);
        return shares.stream().map(s -> {
            DashboardShareVO vo = new DashboardShareVO();
            vo.setId(s.getId());
            vo.setDashboardId(s.getDashboardId());
            vo.setShareType(s.getShareType());
            vo.setShareToId(s.getShareToId());
            vo.setPermission(s.getPermission());
            vo.setCreatedAt(s.getCreatedAt());
            if ("user".equals(s.getShareType())) {
                SysUser user = sysUserMapper.selectById(s.getShareToId());
                vo.setShareToName(user != null ? user.getRealName() + " (" + user.getUsername() + ")" : "用户#" + s.getShareToId());
            } else if ("role".equals(s.getShareType())) {
                SysRole role = sysRoleMapper.selectById(s.getShareToId());
                vo.setShareToName(role != null ? role.getName() + " (" + role.getCode() + ")" : "角色#" + s.getShareToId());
            }
            return vo;
        }).toList();
    }

    private Long currentUserId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof LoginUser user) || user.getUserId() == null) {
            throw new BizException(401, "未登录");
        }
        return user.getUserId();
    }
}
