/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.dataset.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.customreport.common.BizException;
import com.customreport.common.PageResult;
import com.customreport.infra.exec.SqlExecutor;
import com.customreport.infra.dialect.ProbeWrapper;
import com.customreport.module.datasource.entity.Datasource;
import com.customreport.module.datasource.mapper.DatasourceMapper;
import com.customreport.module.dataset.dto.DatasetFieldRequest;
import com.customreport.module.dataset.dto.DatasetSaveRequest;
import com.customreport.module.dataset.dto.DatasetVO;
import com.customreport.module.dataset.entity.ReportDataset;
import com.customreport.module.dataset.entity.ReportDatasetField;
import com.customreport.module.dataset.entity.ReportMetric;
import com.customreport.module.dataset.mapper.ReportDatasetMapper;
import com.customreport.module.dataset.mapper.ReportDatasetFieldMapper;
import com.customreport.module.dataset.mapper.ReportMetricMapper;
import com.customreport.module.report.entity.ReportDefinition;
import com.customreport.module.report.mapper.ReportDefinitionMapper;
import com.customreport.module.permission.service.PermissionService;
import com.customreport.security.LoginUser;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
@RequiredArgsConstructor
@Slf4j
public class DatasetService {

    private static final int MAX_PAGE_SIZE = 200;
    private static final int MAX_NAME_LENGTH = 100;
    private static final int MAX_CODE_LENGTH = 100;
    private static final int MAX_DESCRIPTION_LENGTH = 500;
    private static final int MAX_FIELD_COUNT = 200;
    private static final Set<String> FIELD_TYPES = Set.of("string", "number", "date", "boolean", "json");

    private final ReportDatasetMapper datasetMapper;
    private final ReportDatasetFieldMapper fieldMapper;
    private final ReportMetricMapper metricMapper;
    private final DatasourceMapper datasourceMapper;
    private final PermissionService permissionService;
    private final SqlExecutor sqlExecutor;
    private final ReportDefinitionMapper reportDefMapper;

    public PageResult<DatasetVO> page(long pageNum, long pageSize, String keyword, Integer status) {
        validatePage(pageNum, pageSize);
        if (status != null && status != 0 && status != 1) {
            throw new BizException(400, "status 只支持 0 或 1");
        }
        Page<ReportDataset> page = Page.of(pageNum, pageSize);
        LambdaQueryWrapper<ReportDataset> query = new LambdaQueryWrapper<>();
        if (!permissionService.isSuperAdmin()) query.eq(ReportDataset::getOwnerId, currentUserId());
        if (keyword != null && !keyword.isBlank()) {
            query.and(w -> w.like(ReportDataset::getName, keyword).or().like(ReportDataset::getCode, keyword));
        }
        if (status != null) query.eq(ReportDataset::getStatus, status);
        query.orderByDesc(ReportDataset::getUpdatedAt).orderByDesc(ReportDataset::getId);
        Page<ReportDataset> result = datasetMapper.selectPage(page, query);
        List<DatasetVO> records = result.getRecords().stream().map(this::toSummary).toList();
        return new PageResult<>(records, result.getTotal(), pageNum, pageSize);
    }

    public DatasetVO get(Long id) {
        ReportDataset dataset = getDataset(id);
        ensureCanView(dataset);
        return toDetail(dataset);
    }

    @Transactional
    public Long create(DatasetSaveRequest request) {
        validateRequest(request);
        Long ownerId = currentUserId();
        ensureCodeAvailable(request.getCode(), null);
        LocalDateTime now = LocalDateTime.now();
        ReportDataset dataset = new ReportDataset();
        dataset.setName(request.getName().trim());
        dataset.setCode(request.getCode().trim());
        dataset.setDatasourceId(request.getDatasourceId());
        dataset.setSqlTemplate(request.getSqlTemplate().trim());
        dataset.setDescription(request.getDescription());
        dataset.setOwnerId(ownerId);
        dataset.setStatus(request.getStatus() == null ? 1 : request.getStatus());
        dataset.setVersionNo(1);
        dataset.setCreatedAt(now);
        dataset.setUpdatedAt(now);
        datasetMapper.insert(dataset);
        replaceFields(dataset.getId(), request.getFields(), now);
        return dataset.getId();
    }

    @Transactional
    public void update(Long id, DatasetSaveRequest request) {
        validateRequest(request);
        ReportDataset dataset = getDataset(id);
        ensureNotManagedAssetDataset(dataset);
        ensureCanManage(dataset);
        ensureCodeAvailable(request.getCode(), id);
        LocalDateTime now = LocalDateTime.now();
        dataset.setName(request.getName().trim());
        dataset.setCode(request.getCode().trim());
        dataset.setDatasourceId(request.getDatasourceId());
        dataset.setSqlTemplate(request.getSqlTemplate().trim());
        dataset.setDescription(request.getDescription());
        dataset.setStatus(request.getStatus() == null ? dataset.getStatus() : request.getStatus());
        dataset.setVersionNo(dataset.getVersionNo() == null ? 1 : dataset.getVersionNo() + 1);
        dataset.setUpdatedAt(now);
        datasetMapper.updateById(dataset);
        replaceFields(dataset.getId(), request.getFields(), now);
    }

    @Transactional
    public void delete(Long id) {
        ReportDataset dataset = getDataset(id);
        ensureNotManagedAssetDataset(dataset);
        ensureCanManage(dataset);
        Long metricCount = metricMapper.selectCount(new LambdaQueryWrapper<ReportMetric>()
            .eq(ReportMetric::getDatasetId, id));
        if (metricCount != null && metricCount > 0) {
            throw new BizException("Dataset 已被指标引用，请先删除指标");
        }
        // Phase 2c: 检查是否有报表引用该 Dataset
        Long reportCount = reportDefMapper.selectCount(new LambdaQueryWrapper<ReportDefinition>()
            .eq(ReportDefinition::getDatasetId, id));
        if (reportCount != null && reportCount > 0) {
            throw new BizException("Dataset 已被报表引用，请先解除报表关联");
        }
        datasetMapper.deleteById(id);
    }

    private void ensureNotManagedAssetDataset(ReportDataset dataset) {
        if ("DATA_COLLECTION_ASSET".equals(dataset.getSourceType())) {
            throw new BizException(403, "采集资产 Dataset 为系统受控映射，不允许修改或删除");
        }
    }

    /**
     * Phase 2c: 自动发现 Dataset SQL 字段。
     * 执行 {@code SELECT * FROM (sqlTemplate) AS _ds LIMIT 0} 获取列元数据。
     * 将 #{name} 占位符替换为 NULL 以通过参数校验。
     *
     * @param id Dataset ID
     * @return 字段列表（不含持久化，仅用于预览）
     */
    public List<DatasetFieldRequest> discoverFields(Long id) {
        ReportDataset dataset = getDataset(id);
        ensureCanView(dataset);

        // ProbeWrapper: 去AS别名(Oracle合法) + trim/去尾分号 + #{...}→NULL;
        // LIMIT 0 最后追加, 交由 SqlExecutor 既有 LIMIT→ROWNUM 方言转换 (fix-oracle-dialect-wrapping)
        String wrapperSql = ProbeWrapper.probe(dataset.getSqlTemplate(), 0);

        List<DatasetFieldRequest> fields = new java.util.ArrayList<>();
        try {
            com.customreport.infra.exec.ExecutionResult result = sqlExecutor.execute(
                dataset.getDatasourceId(), wrapperSql, java.util.Map.of(), 0, 10);
            for (com.customreport.infra.exec.ColumnMeta col : result.getColumns()) {
                DatasetFieldRequest field = new DatasetFieldRequest();
                field.setFieldName(col.getKey());
                field.setFieldLabel(col.getKey());
                field.setFieldType(inferFieldType(col.getType()));
                field.setIsDimension(true);
                field.setIsMeasure(false);
                field.setIsFilterable(true);
                fields.add(field);
            }
            return fields;
        } catch (Exception e) {
            log.warn("字段自动发现失败 datasetId={}: {}", id, e.getMessage());
            throw new BizException("字段自动发现失败: " + e.getMessage()
                + "，请手动配置字段");
        }
    }

    /**
     * 将 JDBC 类型名映射为内部字段类型。
     */
    private String inferFieldType(String jdbcTypeName) {
        if (jdbcTypeName == null) return "string";
        String upper = jdbcTypeName.toUpperCase(Locale.ROOT);
        if (upper.contains("INT") || upper.contains("FLOAT") || upper.contains("DOUBLE")
            || upper.contains("DECIMAL") || upper.contains("NUMERIC") || upper.contains("REAL")) {
            return "number";
        }
        if (upper.contains("DATE") || upper.contains("TIME") || upper.contains("TIMESTAMP")) {
            return "date";
        }
        if (upper.contains("BOOL")) {
            return "boolean";
        }
        return "string";
    }

    private void validateRequest(DatasetSaveRequest request) {
        if (request == null) throw new BizException(400, "Dataset 请求不能为空");
        if (request.getName() == null || request.getName().isBlank()) {
            throw new BizException(400, "Dataset 名称不能为空");
        }
        if (request.getCode() == null || request.getCode().isBlank()) {
            throw new BizException(400, "Dataset 编码不能为空");
        }
        if (!request.getCode().trim().matches("[A-Za-z][A-Za-z0-9_-]*")) {
            throw new BizException(400, "Dataset 编码须以字母开头，只能包含字母、数字、下划线和连字符");
        }
        if (request.getName().trim().length() > MAX_NAME_LENGTH) {
            throw new BizException(400, "Dataset 名称长度不能超过 " + MAX_NAME_LENGTH);
        }
        if (request.getCode().trim().length() > MAX_CODE_LENGTH) {
            throw new BizException(400, "Dataset 编码长度不能超过 " + MAX_CODE_LENGTH);
        }
        if (request.getDescription() != null && request.getDescription().length() > MAX_DESCRIPTION_LENGTH) {
            throw new BizException(400, "Dataset 描述长度不能超过 " + MAX_DESCRIPTION_LENGTH);
        }
        if (request.getStatus() != null && request.getStatus() != 0 && request.getStatus() != 1) {
            throw new BizException(400, "status 只支持 0 或 1");
        }
        if (request.getDatasourceId() == null) throw new BizException(400, "数据源不能为空");
        Datasource datasource = datasourceMapper.selectById(request.getDatasourceId());
        if (datasource == null) throw new BizException(400, "数据源不存在: " + request.getDatasourceId());
        if (request.getSqlTemplate() == null || request.getSqlTemplate().isBlank()) {
            throw new BizException(400, "Dataset SQL 模板不能为空");
        }
        if (request.getSqlTemplate().contains("{ds:")) {
            // 保存期闸: 数据集自身禁止嵌套引用虚拟表 (spec §3 / 校验5 的源头防线)
            throw new BizException(400, "数据集[" + request.getName() + "]的SQL不允许嵌套引用虚拟表");
        }
        sqlExecutor.validateSelectOnlySql(request.getDatasourceId(), request.getSqlTemplate().trim());
        validateFields(request.getFields());
    }

    private void validateFields(List<DatasetFieldRequest> fields) {
        if (fields == null) return;
        if (fields.size() > MAX_FIELD_COUNT) {
            throw new BizException(400, "Dataset 字段数量不能超过 " + MAX_FIELD_COUNT);
        }
        Set<String> names = new HashSet<>();
        for (int i = 0; i < fields.size(); i++) {
            DatasetFieldRequest field = fields.get(i);
            if (field == null || field.getFieldName() == null || field.getFieldName().isBlank()) {
                throw new BizException(400, "第 " + (i + 1) + " 个字段名称不能为空");
            }
            String name = field.getFieldName().trim();
            if (!name.matches("[\\p{L}_][\\p{L}\\p{N}_]*")) {
                throw new BizException(400, "字段名格式无效: " + name);
            }
            if (!names.add(name.toLowerCase(Locale.ROOT))) {
                throw new BizException(400, "Dataset 字段重复: " + name);
            }
            String type = field.getFieldType() == null || field.getFieldType().isBlank()
                ? "string" : field.getFieldType().trim().toLowerCase(Locale.ROOT);
            if (!FIELD_TYPES.contains(type)) throw new BizException(400, "不支持的字段类型: " + type);
        }
    }

    private void replaceFields(Long datasetId, List<DatasetFieldRequest> requests, LocalDateTime now) {
        fieldMapper.deleteByDatasetId(datasetId);
        if (requests == null) return;
        for (int i = 0; i < requests.size(); i++) {
            DatasetFieldRequest request = requests.get(i);
            ReportDatasetField field = new ReportDatasetField();
            field.setDatasetId(datasetId);
            field.setFieldName(request.getFieldName().trim());
            field.setFieldLabel(request.getFieldLabel() == null || request.getFieldLabel().isBlank()
                ? request.getFieldName().trim() : request.getFieldLabel().trim());
            field.setFieldType(request.getFieldType() == null || request.getFieldType().isBlank()
                ? "string" : request.getFieldType().trim().toLowerCase(Locale.ROOT));
            field.setIsDimension(Boolean.TRUE.equals(request.getIsDimension()));
            field.setIsMeasure(Boolean.TRUE.equals(request.getIsMeasure()));
            field.setIsFilterable(!Boolean.FALSE.equals(request.getIsFilterable()));
            field.setMaskRule(request.getMaskRule());
            field.setSortOrder(i);
            field.setCreatedAt(now);
            field.setUpdatedAt(now);
            fieldMapper.insert(field);
        }
    }

    private DatasetVO toSummary(ReportDataset dataset) {
        DatasetVO vo = copy(dataset);
        vo.setFields(null);
        return vo;
    }

    private DatasetVO toDetail(ReportDataset dataset) {
        DatasetVO vo = copy(dataset);
        vo.setFields(fieldMapper.selectByDatasetId(dataset.getId()));
        return vo;
    }

    private DatasetVO copy(ReportDataset dataset) {
        DatasetVO vo = new DatasetVO();
        BeanUtils.copyProperties(dataset, vo);
        return vo;
    }

    private ReportDataset getDataset(Long id) {
        ReportDataset dataset = datasetMapper.selectById(id);
        if (dataset == null) throw new BizException("Dataset 不存在: " + id);
        return dataset;
    }

    private void ensureCodeAvailable(String code, Long currentId) {
        ReportDataset existing = datasetMapper.selectByCode(code.trim());
        if (existing != null && !existing.getId().equals(currentId)) {
            throw new BizException(409, "Dataset 编码已存在: " + code);
        }
    }

    public void ensureCanView(ReportDataset dataset) {
        if (permissionService.isSuperAdmin()) return;
        if (dataset.getOwnerId() == null || !dataset.getOwnerId().equals(currentUserId())) {
            throw new BizException(403, "无权查看此 Dataset");
        }
    }

    public void ensureCanManage(ReportDataset dataset) {
        if (permissionService.isSuperAdmin()) return;
        if (dataset.getOwnerId() == null || !dataset.getOwnerId().equals(currentUserId())) {
            throw new BizException(403, "仅 Dataset 所有者或 SUPER_ADMIN 可操作");
        }
    }

    private void validatePage(long pageNum, long pageSize) {
        if (pageNum < 1) throw new BizException(400, "pageNum 必须大于 0");
        if (pageSize < 1 || pageSize > MAX_PAGE_SIZE) {
            throw new BizException(400, "pageSize 必须在 1 到 " + MAX_PAGE_SIZE + " 之间");
        }
    }

    private Long currentUserId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof LoginUser user) || user.getUserId() == null) {
            throw new BizException(401, "未登录");
        }
        return user.getUserId();
    }
}
