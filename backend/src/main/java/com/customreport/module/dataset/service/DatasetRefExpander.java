/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.dataset.service;

import com.customreport.common.BizException;
import com.customreport.module.dataset.entity.ReportDataset;
import com.customreport.module.dataset.mapper.ReportDatasetMapper;
import com.customreport.infra.dialect.ProbeWrapper;
import com.customreport.infra.exec.SqlExecutor;
import com.customreport.module.datasource.entity.Datasource;
import com.customreport.module.datasource.mapper.DatasourceMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 数据集虚拟表展开器：校验(7项) + 展开 + 收集行级权限参数。
 * 语法: {ds:数据集编码} 别名 —— 见 docs/superpowers/specs/2026-09-24-dataset-virtual-table-design.md §3
 * 展开: {ds:code} alias → ( 数据集SQL[含行级权限装饰] ) alias   —— 不用 AS, 兼容 Oracle
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class DatasetRefExpander {

    /** 合法引用: {ds:code} + 空白 + [可选 AS +] 别名 — group(3)=AS部分(可null), group(4)=真别名 */
    private static final Pattern REF = Pattern.compile("\\{ds:([^{}\\s]+)\\}(\\s+)((?:[Aa][Ss])\\s+)?([^\\s,()]+)");
    /** 不能当别名的 SQL 关键字（引用后紧跟这些词 = 用户忘了写别名） */
    private static final Set<String> NOT_AN_ALIAS = Set.of(
        "WHERE", "JOIN", "LEFT", "RIGHT", "INNER", "OUTER", "FULL", "CROSS",
        "GROUP", "ORDER", "HAVING", "LIMIT", "OFFSET", "UNION", "ON", "WINDOW", "FETCH");

    private final ReportDatasetMapper datasetMapper;
    private final DataScopeService dataScopeService;
    private final SqlExecutor sqlExecutor;
    private final DatasourceMapper datasourceMapper;

    /** 展开结果: SQL + 引用数据集贡献的行级权限参数 */
    public record Expanded(String sql, Map<String, Object> scopeParams) {}

    public Expanded expand(String reportSql, Long reportDatasourceId, Long userId) {
        if (reportSql == null || !reportSql.contains("{ds:")) {
            return new Expanded(reportSql == null ? "" : reportSql, Map.of());
        }

        // 校验7: {ds: 未闭合检测
        String stripped = reportSql.replaceAll("\\{ds:[^{}]*\\}", "");
        if (stripped.contains("{ds:")) {
            int idx = stripped.indexOf("{ds:");
            throw new BizException("第" + lineNumberOf(stripped, idx) + "行: {ds: 未正确闭合");
        }

        Matcher m = REF.matcher(reportSql);
        StringBuilder out = new StringBuilder();
        Set<String> aliases = new LinkedHashSet<>();
        Map<String, Object> scopeParams = new HashMap<>();
        int last = 0;

        while (m.find()) {
            String code = m.group(1);
            String alias = m.group(4);
            boolean userWroteAs = m.group(3) != null;

            // 校验0: AS 别名的方言感知 (报表设计已选数据源, 展开时按 dbType 判定 — 用户裁定#1)
            if (userWroteAs) {
                Datasource reportDs = reportDatasourceId == null
                    ? null : datasourceMapper.selectById(reportDatasourceId);
                String dbType = reportDs == null || reportDs.getDbType() == null
                    ? "" : reportDs.getDbType().toLowerCase(Locale.ROOT);
                if (dbType.isEmpty()) {
                    throw new BizException("无法识别数据源类型，不支持表别名 AS，请去掉 AS: {ds:" + code + "} a");
                }
                if (dbType.contains("oracle")) {
                    throw new BizException("Oracle 数据源不支持表别名 AS，请去掉 AS: {ds:" + code + "} a");
                }
                // 支持 AS 的方言(PG/MySQL等): 接受, 输出仍归一为无 AS 形式(全方言安全)
            }
            // 校验4: 别名必填(防关键字误吞/"AS 单独结尾被当别名") + 唯一
            if (alias == null || alias.isEmpty()
                || NOT_AN_ALIAS.contains(alias.toUpperCase(Locale.ROOT))
                || "AS".equalsIgnoreCase(alias)) {
                throw new BizException("虚拟表引用必须带唯一别名: {ds:" + code + "} a");
            }
            if (!aliases.add(alias)) {
                throw new BizException("别名重复: " + alias);
            }
            // 校验1: 数据集存在且启用 (code 未命中按名称回退给引导)
            ReportDataset ds = datasetMapper.selectByCode(code);
            if (ds == null) {
                ReportDataset byName = datasetMapper.selectByName(code);
                if (byName == null) {
                    throw new BizException("数据集不存在或已禁用: " + code);
                }
                if (byName.getCode() == null || byName.getCode().isBlank()) {
                    throw new BizException("数据集[" + byName.getName() + "]未设置编码，无法被虚拟表引用");
                }
                throw new BizException("数据集引用应使用编码，请写 {ds:" + byName.getCode() + "}");
            }
            if (ds.getStatus() == null || ds.getStatus() != 1) {
                throw new BizException("数据集不存在或已禁用: " + code);
            }
            // 校验5: 嵌套禁止
            String inner = ds.getSqlTemplate() == null ? "" : ds.getSqlTemplate().trim();
            if (inner.contains("{ds:")) {
                throw new BizException("数据集[" + ds.getName() + "]的SQL不允许嵌套引用虚拟表");
            }
            // 校验3: 同一数据源
            if (reportDatasourceId == null || !reportDatasourceId.equals(ds.getDatasourceId())) {
                throw new BizException("数据集[" + ds.getName() + "]与报表不在同一数据源，暂不支持跨源关联");
            }
            // 一次解析同时产出 SQL 与参数，避免规则/角色在并发变更时错配。
            ResolvedDataScope scope = dataScopeService.resolve(ds.getId(), userId);
            if (!scope.explanation().whereClause().isBlank()) {
                // Dataset SQL 可能自带 ORDER BY/LIMIT，权限条件必须加在包装后的外层。
                inner = ProbeWrapper.wrapSubqueryPreservingPlaceholders(inner);
                inner = dataScopeService.decorateSql(inner, scope);
            }
            scopeParams.putAll(scope.params());
            out.append(reportSql, last, m.start()).append("(").append(inner).append(") ").append(alias);
            last = m.end();
        }

        String tail = reportSql.substring(last);
        if (tail.contains("{ds:")) {
            // 未被 REF 匹配的残留引用（{ds:} 空编码、编码含空白等）→ 格式错误
            throw new BizException("虚拟表引用格式错误，应为 {ds:数据集编码}");
        }
        String expanded = out.append(tail).toString();
        // 校验6: 展开后 select-only 终检
        sqlExecutor.validateSelectOnlySql(reportDatasourceId, expanded);
        log.debug("【虚拟表展开】引用数={}, 展开后长度={}", aliases.size(), expanded.length());
        return new Expanded(expanded, new HashMap<>(scopeParams));
    }

    private int lineNumberOf(String text, int index) {
        int line = 1;
        for (int i = 0; i < index && i < text.length(); i++) {
            if (text.charAt(i) == '\n') line++;
        }
        return line;
    }
}
