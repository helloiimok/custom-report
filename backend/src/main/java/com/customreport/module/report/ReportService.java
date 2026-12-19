/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.report;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.customreport.common.BizException;
import com.customreport.common.PageResult;
import com.customreport.infra.audit.AuditService;
import com.customreport.infra.exec.ColumnMeta;
import com.customreport.infra.exec.ExecutionResult;
import com.customreport.infra.exec.SqlExecutor;
import com.customreport.common.contract.CompositeReportQueryService;
import com.customreport.common.contract.CompositeSubReportRef;
import com.customreport.common.contract.ReportScheduleLifecycleService;
import com.customreport.common.contract.ReportVersionLifecycleService;
import com.customreport.module.dataset.service.DatasetRefExpander;
import com.customreport.module.report.service.ReportExecutableService;
import com.customreport.module.datasource.entity.Datasource;
import com.customreport.module.datasource.mapper.DatasourceMapper;
import com.customreport.common.contract.ReportMaskingService;
import com.customreport.common.contract.ReportMaskingService.MaskRule;
import com.customreport.common.contract.ColumnDictionaryService;
import com.customreport.common.contract.ReportStyleService;
import com.customreport.common.contract.ResourceCreationQuota;
import com.customreport.module.permission.service.PermissionService;
import com.customreport.module.executionlog.ExecutionLogService;
import com.customreport.module.message.service.NotificationService;
import com.customreport.module.report.dto.ExecuteRequest;
import com.customreport.module.report.dto.ExecuteResponse;
import com.customreport.module.report.dto.FilterCondition;
import com.customreport.module.report.dto.ReportExportDefinition;
import com.customreport.module.report.dto.ReportRequest;
import com.customreport.module.report.dto.ReportVO;
import com.customreport.module.report.entity.ReportDefinition;
import com.customreport.module.report.entity.ReportParam;
import com.customreport.module.report.mapper.ReportDefinitionMapper;
import com.customreport.module.report.mapper.ReportParamMapper;
import com.customreport.security.LoginUser;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class ReportService {

    private final ReportDefinitionMapper defMapper;
    private final ReportParamMapper paramMapper;
    private final DatasourceMapper datasourceMapper;
    private final SqlExecutor sqlExecutor;
    private final ReportStyleService styleEngine;
    private final AuditService auditService;
    private final CompositeReportQueryService compositeReportQueryService;
    private final ReportMaskingService maskService;
    private final ColumnDictionaryService columnDictService;
    private final PermissionService permissionService;
    private final ExecutionLogService executionLogService;
    private final ReportScheduleLifecycleService scheduleLifecycleService;
    private final NotificationService notificationService;
    private final ReportVersionLifecycleService versionService;
    private final ReportExecutableService executableService;
    private final DatasetRefExpander datasetRefExpander;
    private final ResourceCreationQuota tenantQuotaService;

    @Value("${app.slow-query.threshold-ms:5000}")
    private long slowQueryThresholdMs;

    public PageResult<ReportVO> page(long pageNum, long pageSize, String keyword, Long categoryId) {
        // M7-D: 权限过滤 — 可见报表 = 分类授权 ∪ 报表级单独授权
        Set<Long> allowedCats = permissionService.visibleCategoryIds();     // null = 全部 (SUPER_ADMIN)
        Set<Long> allowedReports = permissionService.visibleReportIds();    // null = 全部 (SUPER_ADMIN)
        Page<ReportDefinition> page = new Page<>(pageNum, pageSize);
        LambdaQueryWrapper<ReportDefinition> w = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) w.like(ReportDefinition::getName, keyword);

        if (allowedCats != null) {
            // 非超管: 需要过滤
            boolean hasCats = !allowedCats.isEmpty();
            boolean hasReports = allowedReports != null && !allowedReports.isEmpty();

            if (categoryId != null) {
                // 显式传 categoryId: 分类授权内的全部 + 分类外但单独授权的
                boolean catAllowed = allowedCats.contains(categoryId);
                if (catAllowed) {
                    w.eq(ReportDefinition::getCategoryId, categoryId);
                } else if (hasReports) {
                    // 分类未授权, 只看该分类内单独授权的报表
                    w.eq(ReportDefinition::getCategoryId, categoryId)
                     .in(ReportDefinition::getId, allowedReports);
                } else {
                    return new PageResult<>(List.of(), 0, pageNum, pageSize);
                }
            } else {
                // 不传 categoryId: (categoryId IN allowedCats) OR (id IN allowedReports)
                if (!hasCats && !hasReports) {
                    return new PageResult<>(List.of(), 0, pageNum, pageSize);
                }
                w.and(q -> {
                    if (hasCats) q.in(ReportDefinition::getCategoryId, allowedCats);
                    if (hasReports) {
                        if (hasCats) q.or();
                        q.in(ReportDefinition::getId, allowedReports);
                    }
                });
            }
        } else {
            // 超管: 无权限过滤
            if (categoryId != null) w.eq(ReportDefinition::getCategoryId, categoryId);
        }

        w.orderByDesc(ReportDefinition::getId);
        Page<ReportDefinition> result = defMapper.selectPage(page, w);
        List<ReportVO> vos = result.getRecords().stream().map(this::toVO).collect(Collectors.toList());
        return new PageResult<>(vos, result.getTotal(), pageNum, pageSize);
    }

    public ReportVO get(Long id) {
        ReportDefinition d = defMapper.selectById(id);
        if (d == null) throw new BizException(404, "报表不存在: " + id);
        ensureCanAccess(d);
        return toVO(d);
    }

    @Transactional
    public Long create(ReportRequest req) {
        validate(req);
        tenantQuotaService.assertCanAddReport();
        ReportDefinition d = new ReportDefinition();
        BeanUtils.copyProperties(req, d, "params", "id");
        if (d.getIsComposite() == null) d.setIsComposite(false);
        d.setMetricIds(metricIdsToString(req.getMetricIds()));
        d.setCreatedAt(LocalDateTime.now());
        d.setUpdatedAt(LocalDateTime.now());
        defMapper.insert(d);
        saveParams(d.getId(), req.getParams());
        if (Boolean.TRUE.equals(d.getIsComposite()) && req.getSubReportIds() != null) {
            compositeReportQueryService.replaceSubReportRefs(d.getId(), req.getSubReportIds());
        }
        return d.getId();
    }

    @Transactional
    public void update(ReportRequest req) {
        if (req.getId() == null) throw new BizException("id 不能为空");
        validate(req);
        ReportDefinition d = defMapper.selectById(req.getId());
        if (d == null) throw new BizException(404, "报表不存在: " + req.getId());
        ensureCanAccess(d);
        versionService.createSnapshotIfFeatureEnabled(req.getId(), "update", null);
        BeanUtils.copyProperties(req, d, "params", "createdAt");
        d.setMetricIds(metricIdsToString(req.getMetricIds()));
        d.setUpdatedAt(LocalDateTime.now());
        defMapper.updateById(d);
        paramMapper.deleteByReportId(req.getId());
        saveParams(req.getId(), req.getParams());
        if (Boolean.TRUE.equals(d.getIsComposite()) && req.getSubReportIds() != null) {
            compositeReportQueryService.replaceSubReportRefs(d.getId(), req.getSubReportIds());
        }
    }

    @Transactional
    public void delete(Long id) {
        ReportDefinition d = defMapper.selectById(id);
        if (d == null) throw new BizException(404, "报表不存在: " + id);
        ensureCanAccess(d);
        paramMapper.deleteByReportId(id);
        scheduleLifecycleService.deleteSchedulesForReport(id);
        defMapper.deleteById(id);
    }

    /**
     * 导出报表定义（含参数、脱敏规则、合订子报表）
     */
    public ReportExportDefinition exportDefinition(Long reportId) {
        ReportDefinition d = defMapper.selectById(reportId);
        if (d == null) throw new BizException(404, "报表不存在: " + reportId);

        ReportExportDefinition def = new ReportExportDefinition();
        BeanUtils.copyProperties(d, def);
        def.setParams(paramMapper.selectByReportId(reportId));
        def.setMasks(maskService.listMasks(reportId));
        if (Boolean.TRUE.equals(d.getIsComposite())) {
            def.setSubReportIds(compositeReportQueryService.listSubReportRefs(reportId).stream()
                .map(CompositeSubReportRef::subReportId)
                .collect(java.util.stream.Collectors.toList()));
        }
        return def;
    }

    /**
     * 导入报表定义。code 已存在则覆盖更新，不存在则新建。
     */
    public Map<String, Object> previewImportDefinition(ReportExportDefinition def) {
        if (def.getName() == null || def.getName().isBlank()) {
            throw new BizException("名称不能为空");
        }
        Map<String, Object> result = new HashMap<>();
        result.put("importName", def.getName());
        result.put("importCode", def.getCode());
        result.put("paramCount", def.getParams() != null ? def.getParams().size() : 0);
        result.put("maskCount", def.getMasks() != null ? def.getMasks().size() : 0);
        result.put("isComposite", Boolean.TRUE.equals(def.getIsComposite()));

        ReportDefinition existing = null;
        if (def.getCode() != null && !def.getCode().isBlank()) {
            existing = defMapper.selectByCode(def.getCode());
        }
        if (existing != null) {
            result.put("action", "updated");
            result.put("existingId", existing.getId());
            result.put("existingName", existing.getName());
            result.put("existingUpdatedAt", existing.getUpdatedAt());
            result.put("nameChanged", !def.getName().equals(existing.getName()));
            result.put("sqlChanged", !java.util.Objects.equals(def.getSqlTemplate(), existing.getSqlTemplate()));
        } else {
            result.put("action", "new");
        }
        return result;
    }

    @Transactional
    public Map<String, Object> importDefinition(ReportExportDefinition def) {
        if (def.getName() == null || def.getName().isBlank()) {
            throw new BizException("名称不能为空");
        }

        // 查找是否已有同 code 的报表
        ReportDefinition existing = null;
        if (def.getCode() != null && !def.getCode().isBlank()) {
            existing = defMapper.selectByCode(def.getCode());
        }

        Map<String, Object> result = new HashMap<>();
        if (existing != null) {
            // 更新
            BeanUtils.copyProperties(def, existing, "params", "id", "createdAt");
            existing.setUpdatedAt(LocalDateTime.now());
            defMapper.updateById(existing);
            Long reportId = existing.getId();

            paramMapper.deleteByReportId(reportId);
            saveParams(reportId, def.getParams());

            maskService.replaceMasks(reportId, def.getMasks());

            if (Boolean.TRUE.equals(existing.getIsComposite()) && def.getSubReportIds() != null) {
                compositeReportQueryService.replaceSubReportRefs(reportId, def.getSubReportIds());
            }

            result.put("reportId", reportId);
            result.put("action", "updated");
        } else {
            // 新建
            tenantQuotaService.assertCanAddReport();
            ReportDefinition d = new ReportDefinition();
            BeanUtils.copyProperties(def, d, "params", "id", "masks", "subReportIds");
            if (d.getIsComposite() == null) d.setIsComposite(false);
            d.setCreatedAt(LocalDateTime.now());
            d.setUpdatedAt(LocalDateTime.now());
            defMapper.insert(d);
            Long reportId = d.getId();

            saveParams(reportId, def.getParams());
            maskService.replaceMasks(reportId, def.getMasks());

            if (Boolean.TRUE.equals(d.getIsComposite()) && def.getSubReportIds() != null) {
                compositeReportQueryService.replaceSubReportRefs(reportId, def.getSubReportIds());
            }

            result.put("reportId", reportId);
            result.put("action", "created");
        }
        return result;
    }

    /**
     * 动态过滤SQL模板：非必填参数如果为空，删除对应的WHERE条件
     * 解决非必选参数不填写时，WHERE条件出现xxx = null的错误
     */
    public String filterEmptyOptionalParams(String sqlTemplate, List<ReportParam> declaredParams, Map<String, Object> actualParams) {
        if (sqlTemplate == null || sqlTemplate.isBlank() || declaredParams == null || declaredParams.isEmpty()) {
            return sqlTemplate;
        }
        final Map<String, Object> params = actualParams == null ? Map.of() : actualParams;
        String sql = sqlTemplate;
        // 第一步: 找出所有非必填且为空的参数名(按字段名匹配, 不依赖占位符)
        // 模板中可能使用 #{paramName} 或 #{dictCode} 形式引用, 但 WHERE 条件中总会出现字段名
        // 例: WHERE AAC001 = #{region} - 占位符是 region(AAR008字典), 字段是 AAC001
        // 例: WHERE AAR008 = #{AAR008} - 占位符与字段同名
        Set<String> emptyParamNames = declaredParams.stream()
                .filter(p -> !Boolean.TRUE.equals(p.getIsRequired()))
                .map(ReportParam::getParamName)
                .filter(paramName -> paramName != null && !paramName.isBlank())
                .filter(paramName -> {
                    Object value = params.get(paramName);
                    return value == null || (value instanceof String s && s.isBlank());
                })
                .collect(Collectors.toSet());
        if (emptyParamNames.isEmpty()) return sql;
        // 第二步: 对每个空字段名, 扫描 SQL 中 WHERE/AND/OR 后的条件, 若该字段在条件中, 删除整段
        for (String emptyName : emptyParamNames) {
            String fieldRegex = "(?i)(?<=\\bWHERE\\b|\\bAND\\b|\\bOR\\b)\\s+\\b" + java.util.regex.Pattern.quote(emptyName) + "\\b[^;)]*?(?=\\bAND\\b|\\bOR\\b|\\)|;|$)";
            java.util.regex.Pattern fp = java.util.regex.Pattern.compile(fieldRegex, java.util.regex.Pattern.CASE_INSENSITIVE);
            java.util.regex.Matcher fm = fp.matcher(sql);
            while (fm.find()) {
                sql = sql.replace(fm.group(0), " ");
            }
        }
        // 第三步: 清理多余的 AND/OR/WHERE
        sql = sql.replaceAll("(?i)\\bWHERE\\s+(AND|OR)\\b", " WHERE ");
        sql = sql.replaceAll("(?i)\\b(AND|OR)\\s+(AND|OR)\\b", "  ");
        sql = sql.replaceAll("(?i)\\bWHERE\\s*$", " ");
        sql = sql.replaceAll("\\s+", " ").trim();
        if (sql.toUpperCase().trim().endsWith(" WHERE")) {
            sql = sql.substring(0, sql.trim().length() - 6).trim();
        }
        log.debug("【动态SQL处理】原始模板: {}", sqlTemplate);
        log.debug("【动态SQL处理】过滤后: {}", sql);
        return sql;
    }

    /**
     * 任务 add-custom-result-filter 2.1-2.3:
     *   - 当 req.filters 为空时:直接执行 legacy sqlExecutor.execute,行为完全不变
     *   - 当 req.filters 非空时:先执行一次拿列元数据 -> 列白名单校验 -> 子查询包裹
     *     (SELECT * FROM (原SQL) ufq WHERE 条件) -> 重执行。
     *     包裹原因:Oracle/PG 不允许同层 WHERE 引用 SELECT 别名; 包一层后别名即外层列名,
     *     且语义 = "先得结果集(含原 ROWNUM/LIMIT 截断), 再在其上筛选"
     *   - 所有 value 通过 #{uf*} 占位符参数化绑定,绝不参与字符串拼接;
     *     列名来自结果集元数据白名单, 加双引号引用
     */
    private ExecutionResult runSqlWithFilters(Long reportId, Long dsId, String baseSql,
                                              Map<String, Object> actualParams,
                                              ExecuteRequest req) {
        boolean hasFilters = req != null && req.getFilters() != null && !req.getFilters().isEmpty();
        Integer maxRows   = req == null ? null : req.getMaxRows();
        Integer timeout   = req == null ? null : req.getTimeoutSec();
        Integer offset    = req == null ? null : req.getOffset();
        if (!hasFilters) {
            return sqlExecutor.execute(dsId, baseSql, actualParams, maxRows, timeout, offset, true);
        }

        // 1) 首次执行拿列元数据(用作白名单)
        ExecutionResult first = sqlExecutor.execute(dsId, baseSql, actualParams, maxRows, timeout, offset, true);

        // 2) 列白名单校验 (field 必须精确等于结果集列名/别名)
        Set<String> allowedKeys = first.getColumns().stream()
                .map(ColumnMeta::getKey)
                .collect(Collectors.toSet());
        List<String> badFields = req.getFilters().stream()
                .map(FilterCondition::getField)
                .filter(f -> f != null && !allowedKeys.contains(f))
                .distinct()
                .toList();
        if (!badFields.isEmpty()) {
            throw new BizException(400,
                "字段不在结果集列白名单内: " + String.join(", ", badFields)
                    + "; 允许字段: " + String.join(", ", allowedKeys));
        }

        // 3) 构造筛选条件 (参数化; 列名加双引号: 中文/全角括号别名必须带引号)
        String logic = "OR".equalsIgnoreCase(req.getFilterLogic()) ? "OR" : "AND";
        // 列类型分流: 文本列按字符串绑定 (RawString 跳过 numeric 推断, 否则 PG 报 text = bigint);
        // 数值列保持 String 让 coerceForJdbc 推断成数字 (否则 PG 报 integer = character varying)
        Map<String, String> colTypes = new HashMap<>();
        for (ColumnMeta c : first.getColumns()) {
            colTypes.put(c.getKey(), c.getType());
        }
        StringBuilder extra = new StringBuilder();
        Map<String, Object> extParams = new HashMap<>(actualParams);
        int ufIdx = 0;
        boolean firstClause = true;
        for (FilterCondition fc : req.getFilters()) {
            if (fc == null || fc.getField() == null || fc.getOp() == null) continue;
            String quotedField = '"' + fc.getField() + '"';
            boolean numericCol = isNumericColumnType(colTypes.get(fc.getField()));
            String value = fc.getValue();
            // 字典列反查: 页面显示值(label) -> 库存储值(value), 使下推 SQL 能命中
            value = columnDictService.toStorageValue(reportId, fc.getField(), value);
            StringBuilder one = new StringBuilder();
            switch (fc.getOp()) {
                case "IS NULL" -> one.append(quotedField).append(" IS NULL");
                case "IS NOT NULL" -> one.append(quotedField).append(" IS NOT NULL");
                case "IN" -> {
                    List<String> inValues = value == null ? List.of()
                            : Arrays.stream(value.split("\\r?\\n"))
                                .map(String::trim).filter(s -> !s.isEmpty())
                                .collect(Collectors.toList());
                    if (inValues.isEmpty()) {
                        one.append("1=0"); // IN 无值 -> 恒假, 结果集为空 (符合用户意图)
                    } else {
                        one.append(quotedField).append(" IN (");
                        for (int j = 0; j < inValues.size(); j++) {
                            if (j > 0) one.append(", ");
                            String k = "uf" + (ufIdx++);
                            one.append("#{").append(k).append("}");
                            // IN 的原始行文本先按换行拆好, 但整串 value 已在上方反查过 label;
                            // 逐行再反查以支持 "IN 女\\n男" 多 label 场景
                            String v = columnDictService.toStorageValue(reportId, fc.getField(), inValues.get(j));
                            extParams.put(k, filterBindValue(v, numericCol));
                        }
                        one.append(')');
                    }
                }
                case "LIKE" -> {
                    String k = "uf" + (ufIdx++);
                    one.append(quotedField).append(" LIKE #{").append(k).append("}");
                    extParams.put(k, filterBindValue(value == null ? null : "%" + value + "%", numericCol));
                }
                default -> {
                    // = != > <
                    String k = "uf" + (ufIdx++);
                    one.append(quotedField).append(' ').append(fc.getOp()).append(" #{").append(k).append("}");
                    extParams.put(k, filterBindValue(value, numericCol));
                }
            }
            if (one.isEmpty()) continue;
            if (!firstClause) extra.append(' ').append(logic).append(' ');
            firstClause = false;
            extra.append('(').append(one).append(')');
        }
        if (firstClause) {
            // 全是空/null filter -> 等同没 filter
            return first;
        }

        // 4) 子查询包裹: 外层 WHERE 直接引用结果集列名/别名。
        //    - Oracle/PG 等不允许在同层 WHERE 引用 SELECT 别名; 包一层后别名即外层列名
        //    - 语义 = "先执行原 SQL 得到结果集, 再在结果集上筛选" (含原 ROWNUM/LIMIT 截断)
        //    - 别名必须字母开头: Oracle 标识符不允许以下划线开头 (词法阶段 ORA-00911)
        String inner = baseSql.trim();
        if (inner.endsWith(";")) inner = inner.substring(0, inner.length() - 1).trim();
        String filteredSql = "SELECT * FROM (\n" + inner + "\n) ufq WHERE " + extra;

        // 5) 重执行 (SQL 与首次不同 -> 缓存键不同, 自动避开缓存)
        return sqlExecutor.execute(dsId, filteredSql, extParams, maxRows, timeout, offset, true);
    }

    /**
     * 筛选值绑定策略 (按列类型分流):
     * <ul>
     *   <li>数值列 -> 保持 String, 由 {@code coerceForJdbc} 推断成数字, 匹配 PG 的
     *       {@code integer = $1}; 否则报 {@code integer = character varying}</li>
     *   <li>文本列 -> {@link RawString} 按字符串绑定, 否则 PG 报 {@code text = bigint}</li>
     *   <li>类型未知 -> 文本处理 (安全侧: 字符串绑定在 Oracle/PG 均有隐式/上下文转换)</li>
     * </ul>
     */
    private static Object filterBindValue(String v, boolean numericCol) {
        if (v == null) return null;
        return numericCol ? v : new com.customreport.infra.exec.SqlExecutor.RawString(v);
    }

    /** 判断列类型名是否数值类 (覆盖 PG/Oracle 常见类型名, 如 int8/numeric/NUMBER/decimal/float) */
    private static boolean isNumericColumnType(String type) {
        if (type == null || type.isBlank()) return false;
        String t = type.toLowerCase();
        return t.contains("int") || t.contains("number") || t.contains("numeric")
                || t.contains("float") || t.contains("double") || t.contains("decimal")
                || t.contains("real");
    }
    public ExecuteResponse execute(Long reportId, ExecuteRequest req, String ip, String userAgent) {
        ReportDefinition d = defMapper.selectById(reportId);
        if (d == null) throw new BizException(404, "报表不存在: " + reportId);
        ensureCanAccess(d);
        if (Boolean.TRUE.equals(d.getIsComposite())) throw new BizException("合订报表无 SQL，请调用子报表");
        if (d.getStatus() == null || d.getStatus() != 1) throw new BizException("报表已禁用");

        // 验证必填参数
        List<ReportParam> declared = paramMapper.selectByReportId(reportId);
        Map<String, Object> actual = req == null || req.getParams() == null ? new HashMap<>() : req.getParams();
        for (ReportParam p : declared) {
            if (Boolean.TRUE.equals(p.getIsRequired()) && !actual.containsKey(p.getParamName())) {
                throw new BizException("缺少必填参数: " + p.getParamLabel());
            }
        }

        // Phase 2c: Dataset 模式
        if (d.getDatasetId() != null) {
            return executeFromDataset(d, declared, actual, req, ip, userAgent);
        }

        // 旧 SQL 模式
        LoginUser user = currentUser();
        long start = System.currentTimeMillis();
        ExecutionResult result;
        try {
            ReportExecutableService.ExecutableSql exe = executableService.build(
                d, user == null ? null : user.getUserId());
            if (!exe.scopeParams().isEmpty()) {
                actual = new HashMap<>(actual);
                actual.putAll(exe.scopeParams());
            }
            String processedSql = filterEmptyOptionalParams(exe.sql(), declared, actual);
            result = runSqlWithFilters(reportId, exe.datasourceId(), processedSql, actual, req);
        } catch (BizException e) {
            auditService.log(user == null ? null : user.getUserId(),
                user == null ? "anon" : user.getUsername(), "EXECUTE_REPORT",
                "report", reportId, d.getName(), ip, userAgent,
                Map.of("params", actual, "sql", d.getSqlTemplate()),
                false, e.getMessage(), (int) (System.currentTimeMillis() - start));
            // 记录执行日志，包含最终 SQL 便于排查
            String errorMsg = e.getMessage();
            if (e.getDetails() != null && e.getDetails().containsKey("sql")) {
                errorMsg += " | 最终SQL: " + e.getDetails().get("sql");
            }
            executionLogService.record(reportId, d.getName(),
                user == null ? null : user.getUserId(),
                user == null ? "anon" : user.getUsername(),
                "manual", actual, d.getSqlTemplate(),
                0, (int) (System.currentTimeMillis() - start),
                false, errorMsg, ip);
            throw e;
        }
        auditService.log(user == null ? null : user.getUserId(),
            user == null ? "anon" : user.getUsername(), "EXECUTE_REPORT",
            "report", reportId, d.getName(), ip, userAgent,
            Map.of("params", actual, "rows", result.getTotal(), "durationMs", result.getDurationMs()),
            true, null, (int) (System.currentTimeMillis() - start));
        Map<String, Object> info = new HashMap<>();
        info.put("id", d.getId());
        info.put("name", d.getName());
        info.put("code", d.getCode());
        info.put("datasourceId", d.getDatasourceId());
        info.put("declaredParams", declared);
        maskService.applyMasks(reportId, result);
        columnDictService.applyTransforms(reportId, result);
        applyStyles(reportId, result);
        executionLogService.record(reportId, d.getName(),
            user == null ? null : user.getUserId(),
            user == null ? "anon" : user.getUsername(),
            "manual", actual, d.getSqlTemplate(),
            result.getTotal(), (int) (System.currentTimeMillis() - start),
            true, null, ip);
        alertIfSlow(reportId, d.getName(), user, result.getDurationMs(), result.getTotal());
        int reqMaxRows = (req != null && req.getMaxRows() != null && req.getMaxRows() > 0)
            ? Math.min(req.getMaxRows(), 10000) : 10000;
        boolean hasMore = result.getRows().size() >= reqMaxRows;
        return ExecuteResponse.from(result, info, hasMore);
    }

    /**
     * Phase 2c: 从 Dataset 执行报表。
     * 使用 ReportExecutableService 统一入口构建 SQL，然后通过 SqlExecutor 执行。
     */
    private ExecuteResponse executeFromDataset(ReportDefinition d, List<ReportParam> declared,
                                                Map<String, Object> actual, ExecuteRequest req,
                                                String ip, String userAgent) {
        LoginUser user = currentUser();
        long start = System.currentTimeMillis();
        ExecutionResult result;
        ReportExecutableService.ExecutableSql exe = null;
        try {
            exe = executableService.build(d, user == null ? null : user.getUserId());
            // Phase 3: 合并行级权限参数到实际参数
            if (!exe.scopeParams().isEmpty()) {
                actual = new HashMap<>(actual);
                actual.putAll(exe.scopeParams());
            }
            String processedSql = filterEmptyOptionalParams(exe.sql(), declared, actual);
            Long dsId = req != null && req.getDatasourceId() != null
                ? req.getDatasourceId() : exe.datasourceId();
            result = runSqlWithFilters(d.getId(), dsId, processedSql, actual, req);
        } catch (BizException e) {
            auditService.log(user == null ? null : user.getUserId(),
                user == null ? "anon" : user.getUsername(), "EXECUTE_REPORT",
                "report", d.getId(), d.getName(), ip, userAgent,
                Map.of("params", actual, "datasetId", d.getDatasetId()),
                false, e.getMessage(), (int) (System.currentTimeMillis() - start));
            String errorMsg = e.getMessage();
            if (e.getDetails() != null && e.getDetails().containsKey("sql")) {
                errorMsg += " | 最终SQL: " + e.getDetails().get("sql");
            }
            executionLogService.record(d.getId(), d.getName(),
                user == null ? null : user.getUserId(),
                user == null ? "anon" : user.getUsername(),
                "manual_dataset", actual, null,
                0, (int) (System.currentTimeMillis() - start),
                false, errorMsg, ip);
            throw e;
        }
        Long usedDsId = exe != null ? exe.datasourceId() : null;
        auditService.log(user == null ? null : user.getUserId(),
            user == null ? "anon" : user.getUsername(), "EXECUTE_REPORT",
            "report", d.getId(), d.getName(), ip, userAgent,
            Map.of("params", actual, "datasetId", d.getDatasetId(), "rows", result.getTotal(), "durationMs", result.getDurationMs()),
            true, null, (int) (System.currentTimeMillis() - start));
        Map<String, Object> info = new HashMap<>();
        info.put("id", d.getId());
        info.put("name", d.getName());
        info.put("code", d.getCode());
        info.put("datasourceId", usedDsId);
        info.put("datasetId", d.getDatasetId());
        info.put("declaredParams", declared);
        maskService.applyMasks(d.getId(), result);
        columnDictService.applyTransforms(d.getId(), result);
        applyStyles(d.getId(), result);
        executionLogService.record(d.getId(), d.getName(),
            user == null ? null : user.getUserId(),
            user == null ? "anon" : user.getUsername(),
            "manual", actual, null,
            result.getTotal(), (int) (System.currentTimeMillis() - start),
            true, null, ip);
        alertIfSlow(d.getId(), d.getName(), user, result.getDurationMs(), result.getTotal());
        int reqMaxRows = (req != null && req.getMaxRows() != null && req.getMaxRows() > 0)
            ? Math.min(req.getMaxRows(), 10000) : 10000;
        boolean hasMore = result.getRows().size() >= reqMaxRows;
        return ExecuteResponse.from(result, info, hasMore);
    }

    /**
     * M7-C: 执行报表并返回原始结果 (供 Excel/PDF 导出复用)。
     * 复用权限校验 + 必填校验 + 脱敏, 不写审计 (导出走 GET, 参数少)。
     */
    public ExecutionResult executeForExport(Long reportId, Map<String, Object> params,
                                            Integer maxRows, Integer timeoutSec) {
        ReportDefinition d = defMapper.selectById(reportId);
        if (d == null) throw new BizException(404, "报表不存在: " + reportId);
        ensureCanAccess(d);
        if (Boolean.TRUE.equals(d.getIsComposite())) throw new BizException("合订报表无 SQL");
        if (d.getStatus() == null || d.getStatus() != 1) throw new BizException("报表已禁用");

        List<ReportParam> declared = paramMapper.selectByReportId(reportId);
        Map<String, Object> actual = params == null ? new HashMap<>() : params;
        for (ReportParam p : declared) {
            if (Boolean.TRUE.equals(p.getIsRequired()) && !actual.containsKey(p.getParamName())) {
                throw new BizException("缺少必填参数: " + p.getParamLabel());
            }
        }

        LoginUser user = currentUser();
        ReportExecutableService.ExecutableSql exe = executableService.build(
            d, user == null ? null : user.getUserId());
        if (!exe.scopeParams().isEmpty()) {
            actual = new HashMap<>(actual);
            actual.putAll(exe.scopeParams());
        }
        String processedSql = filterEmptyOptionalParams(exe.sql(), declared, actual);
        ExecutionResult result = sqlExecutor.execute(exe.datasourceId(), processedSql,
            actual, maxRows, timeoutSec);
        maskService.applyMasks(reportId, result);
        columnDictService.applyTransforms(reportId, result);
        applyStyles(reportId, result);
        return result;
    }

    /**
     * 嵌入场景执行 (M9): token 已鉴权, 不做权限/审计, 保留脱敏.
     * 复用必填校验 + 非必填空值过滤.
     */
    public ExecutionResult executeForEmbed(Long reportId, Map<String, Object> params, Long ownerId) {
        if (ownerId == null) throw new BizException(403, "嵌入令牌缺少所有者身份");
        ReportDefinition d = defMapper.selectById(reportId);
        if (d == null) throw new BizException(404, "报表不存在: " + reportId);
        if (Boolean.TRUE.equals(d.getIsComposite())) throw new BizException("合订报表无 SQL");
        if (d.getStatus() == null || d.getStatus() != 1) throw new BizException("报表已禁用");
        List<ReportParam> declared = paramMapper.selectByReportId(reportId);
        Map<String, Object> actual = params == null ? new HashMap<>() : params;
        for (ReportParam p : declared) {
            if (Boolean.TRUE.equals(p.getIsRequired()) && !hasMeaningfulValue(actual, p.getParamName())) {
                throw new BizException("缺少必填参数: " + p.getParamLabel());
            }
        }

        ReportExecutableService.ExecutableSql exe = executableService.build(d, ownerId);
        if (!exe.scopeParams().isEmpty()) {
            actual = new HashMap<>(actual);
            actual.putAll(exe.scopeParams());
        }
        String processedSql = filterEmptyOptionalParams(exe.sql(), declared, actual);
        ExecutionResult result = sqlExecutor.execute(exe.datasourceId(), processedSql, actual, null, null);
        maskService.applyMasks(reportId, result);
        columnDictService.applyTransforms(reportId, result);
        applyStyles(reportId, result);
        return result;
    }

    private boolean hasMeaningfulValue(Map<String, Object> m, String key) {
        Object v = m.get(key);
        if (v == null) return false;
        if (v instanceof String s) return !s.isBlank();
        if (v instanceof java.util.Collection c) return !c.isEmpty();
        return true;
    }

    /**
     * 条件样式求值 (任务4.2): 接入点固定在 applyMasks/applyTransforms 之后 —— 按显示值匹配。
     * 任何异常只丢样式不丢数据 (spec: 配置错误永不断执行)。
     */
    private void applyStyles(Long reportId, ExecutionResult result) {
        try {
            ReportStyleService.StyleMeta meta = styleEngine.evaluate(reportId, result.getColumns(), result.getRows());
            // 无规则/无命中也显式置 null，保持响应契约稳定。
            result.setStyleDefs(meta == null ? null : meta.styleDefs());
            result.setCellStyles(meta == null ? null : meta.cells());
        } catch (Exception e) {
            log.warn("条件样式求值失败(不影响执行结果): reportId={}, {}", reportId, e.getMessage(), e);
        }
    }

    /** M7-D: 检查当前用户是否有权访问该报表 (分类授权 OR 报表级单独授权) */
    public void ensureCanAccess(ReportDefinition d) {
        permissionService.ensureCanAccessReport(d);
    }

    private LoginUser currentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null) return null;
        Object p = auth.getPrincipal();
        return p instanceof LoginUser lu ? lu : null;
    }

    private void saveParams(Long reportId, List<ReportParam> params) {
        if (params == null) return;
        int order = 0;
        for (ReportParam p : params) {
            p.setId(null);
            p.setReportId(reportId);
            p.setSortOrder(order++);
            paramMapper.insert(p);
        }
    }

    private void validate(ReportRequest req) {
        if (Boolean.TRUE.equals(req.getIsComposite())) return;
        // Dataset 模式：不需要 SQL 模板和设计时数据源
        if (req.getDatasetId() != null) {
            return;
        }
        if (req.getDatasourceId() == null) throw new BizException("数据源不能为空");
        Datasource ds = datasourceMapper.selectById(req.getDatasourceId());
        if (ds == null) throw new BizException("数据源不存在: " + req.getDatasourceId());
        if (req.getSqlTemplate() == null || req.getSqlTemplate().isBlank()) {
            throw new BizException("SQL 模板不能为空");
        }
        if (req.getSqlTemplate().contains("{ds:")) {
            // 保存期校验: 数据集存在/同源/别名/嵌套等, 展开结果丢弃, 库中保存用户原SQL
            LoginUser user = currentUser();
            if (user == null || user.getUserId() == null) throw new BizException(401, "未登录");
            datasetRefExpander.expand(req.getSqlTemplate(), req.getDatasourceId(), user.getUserId());
        }
    }

    private ReportVO toVO(ReportDefinition d) {
        ReportVO v = new ReportVO();
        BeanUtils.copyProperties(d, v);
        v.setParams(paramMapper.selectByReportId(d.getId()));
        if (Boolean.TRUE.equals(d.getIsComposite())) {
            v.setSubReports(compositeReportQueryService.listSubReportRefs(d.getId()));
        }
        return v;
    }

    /**
     * 将 List<Long> 指标 ID 转为逗号分隔字符串（用于 DB 存储）。
     */
    private String metricIdsToString(List<Long> metricIds) {
        if (metricIds == null || metricIds.isEmpty()) return null;
        return metricIds.stream()
            .map(String::valueOf)
            .collect(Collectors.joining(","));
    }

    /**
     * 慢查询告警: 执行耗时超过阈值则推送站内消息给 SUPER_ADMIN。
     * 失败仅 WARN, 不影响主流程。
     */
    private void alertIfSlow(Long reportId, String reportName, LoginUser user,
                             long durationMs, int rowCount) {
        if (durationMs < slowQueryThresholdMs) return;
        try {
            String username = user == null ? "匿名" : user.getUsername();
            String title = String.format("【慢查询】%s 耗时 %.1fs", reportName, durationMs / 1000.0);
            String content = String.format(
                "报表「%s」(ID=%d) 执行耗时 %.1fs，超过阈值 %.1fs\n" +
                "执行人: %s\n" +
                "结果行数: %d\n" +
                "时间: %s\n" +
                "建议: 检查 SQL 模板、索引或增加查询条件限制返回行数。",
                reportName, reportId, durationMs / 1000.0,
                slowQueryThresholdMs / 1000.0,
                username, rowCount, java.time.LocalDateTime.now()
            );
            notificationService.sendInbox(title, content, "SLOW_QUERY",
                "report", reportId, "WARN");
            log.warn("⚠ 慢查询告警 report={} duration={}ms threshold={}ms",
                reportId, durationMs, slowQueryThresholdMs);
        } catch (Exception e) {
            log.warn("慢查询告警推送失败 (不影响主流程): {}", e.getMessage());
        }
    }
}

