/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.dataset.service;

import com.customreport.common.BizException;
import com.customreport.module.dataset.entity.ReportDataset;
import com.customreport.module.dataset.mapper.ReportDatasetMapper;
import com.customreport.infra.exec.SqlExecutor;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DatasetRefExpanderTest {

    private static final Long DS = 1L;
    private static final Long USER_ID = 42L;
    private static final ResolvedDataScope NO_SCOPE = new ResolvedDataScope(
        List.of(), Map.of(), new DataScopeExplanation(
            "NO_RULES", false, List.of("REPORT_ADMIN"), "UNION", "AND",
            "No matching rules", List.of(), "", Map.of()));

    @Mock private ReportDatasetMapper datasetMapper;
    @Mock private DataScopeService dataScopeService;
    @Mock private SqlExecutor sqlExecutor;
    @Mock private com.customreport.module.datasource.mapper.DatasourceMapper datasourceMapper;

    @InjectMocks private DatasetRefExpander expander;

    private com.customreport.module.datasource.entity.Datasource datasource(String dbType) {
        com.customreport.module.datasource.entity.Datasource d = new com.customreport.module.datasource.entity.Datasource();
        d.setId(DS);
        d.setDbType(dbType);
        d.setStatus(1);
        return d;
    }

    private ReportDataset ds(String code, String sql) {
        ReportDataset d = new ReportDataset();
        d.setId(9L);
        d.setName("欠薪汇总");
        d.setCode(code);
        d.setDatasourceId(DS);
        d.setSqlTemplate(sql);
        d.setStatus(1);
        return d;
    }

    private void stubNoScope() {
        when(dataScopeService.resolve(9L, USER_ID)).thenReturn(NO_SCOPE);
    }

    @Test
    @DisplayName("合法引用: 展开为 (子查询) 别名, 不带 AS, 其余 SQL 原样保留")
    void expandsValidRefWithoutAsAlias() {
        when(datasetMapper.selectByCode("clue_summary")).thenReturn(ds("clue_summary", "SELECT a, b FROM t1"));
        stubNoScope();

        DatasetRefExpander.Expanded out = expander.expand(
            "SELECT a, c FROM {ds:clue_summary} x LEFT JOIN ab10 c ON c.a = x.a WHERE x.a > 1", DS, USER_ID);

        assertThat(out.sql())
            .contains("FROM (SELECT a, b FROM t1) x LEFT JOIN ab10 c")
            .doesNotContain("{ds:")
            .doesNotContain(") AS x");
        assertThat(out.scopeParams()).isEmpty();
        verify(sqlExecutor).validateSelectOnlySql(DS, out.sql());
    }

    @Test
    @DisplayName("行级权限: 装饰后的子查询 + scopeParams 逐项返回 (Review Focus 1)")
    void expanderCollectsScopeParams() {
        ReportDataset d = ds("clue_summary", "SELECT a FROM t1");
        when(datasetMapper.selectByCode("clue_summary")).thenReturn(d);
        ResolvedDataScope scope = new ResolvedDataScope(
            List.of(), Map.of("_scope_1", "110000"), new DataScopeExplanation(
                "ROW_LEVEL", false, List.of("REPORT_ADMIN"), "UNION", "AND",
                "global AND role", List.of(),
                "org = #{_scope_1}", Map.of("_scope_1", "110000")));
        when(dataScopeService.resolve(9L, USER_ID)).thenReturn(scope);
        when(dataScopeService.decorateSql(anyString(), eq(scope)))
            .thenAnswer(invocation -> invocation.getArgument(0) + " WHERE org = #{_scope_1}");

        DatasetRefExpander.Expanded out = expander.expand(
            "SELECT * FROM {ds:clue_summary} a", DS, USER_ID);

        assertThat(out.sql()).contains(
            "(SELECT * FROM (SELECT a FROM t1) ds WHERE org = #{_scope_1}) a");
        assertThat(out.scopeParams()).containsEntry("_scope_1", "110000");
    }

    @Test
    @DisplayName("数据集不存在 → 中文报错, 不做后续校验")
    void unknownDatasetRejected() {
        when(datasetMapper.selectByCode("nope")).thenReturn(null);
        when(datasetMapper.selectByName("nope")).thenReturn(null);

        assertThatThrownBy(() -> expander.expand("SELECT * FROM {ds:nope} a", DS, USER_ID))
            .isInstanceOf(BizException.class)
            .hasMessage("数据集不存在或已禁用: nope");
        verify(sqlExecutor, never()).validateSelectOnlySql(anyLong(), anyString());
    }

    @Test
    @DisplayName("code 未命中但按名称命中且无编码 → 引导补编码")
    void nameFallbackWithoutCodeGuides() {
        ReportDataset named = ds(null, "SELECT 1");
        when(datasetMapper.selectByCode("欠薪汇总")).thenReturn(null);
        when(datasetMapper.selectByName("欠薪汇总")).thenReturn(named);

        assertThatThrownBy(() -> expander.expand("SELECT * FROM {ds:欠薪汇总} a", DS, USER_ID))
            .isInstanceOf(BizException.class)
            .hasMessage("数据集[欠薪汇总]未设置编码，无法被虚拟表引用");
    }

    @Test
    @DisplayName("code 未命中但按名称命中且有编码 → 引导改用编码")
    void nameFallbackWithCodeGuides() {
        ReportDataset named = ds("real_code", "SELECT 1");
        when(datasetMapper.selectByCode("欠薪汇总")).thenReturn(null);
        when(datasetMapper.selectByName("欠薪汇总")).thenReturn(named);

        assertThatThrownBy(() -> expander.expand("SELECT * FROM {ds:欠薪汇总} a", DS, USER_ID))
            .isInstanceOf(BizException.class)
            .hasMessage("数据集引用应使用编码，请写 {ds:real_code}");
    }

    @Test
    @DisplayName("数据集已禁用 → 同不存在文案")
    void disabledDatasetRejected() {
        ReportDataset d = ds("clue_summary", "SELECT 1");
        d.setStatus(0);
        when(datasetMapper.selectByCode("clue_summary")).thenReturn(d);

        assertThatThrownBy(() -> expander.expand("SELECT * FROM {ds:clue_summary} a", DS, USER_ID))
            .isInstanceOf(BizException.class)
            .hasMessage("数据集不存在或已禁用: clue_summary");
    }

    @Test
    @DisplayName("跨数据源 → 拒绝 (Review Focus 4 前置)")
    void crossDatasourceRejected() {
        ReportDataset d = ds("clue_summary", "SELECT 1");
        d.setDatasourceId(2L);
        when(datasetMapper.selectByCode("clue_summary")).thenReturn(d);

        assertThatThrownBy(() -> expander.expand("SELECT * FROM {ds:clue_summary} a", DS, USER_ID))
            .isInstanceOf(BizException.class)
            .hasMessage("数据集[欠薪汇总]与报表不在同一数据源，暂不支持跨源关联");
    }

    @Test
    @DisplayName("缺别名: 引用后直接 WHERE → 按缺别名报错, 不把 WHERE 当别名 (Review Focus 5)")
    void missingAliasBeforeWhereKeyword() {
        assertThatThrownBy(() -> expander.expand(
            "SELECT * FROM {ds:clue_summary} WHERE a = 1", DS, USER_ID))
            .isInstanceOf(BizException.class)
            .hasMessage("虚拟表引用必须带唯一别名: {ds:clue_summary} a");
    }

    @Test
    @DisplayName("缺别名: 引用后直接 JOIN → 按缺别名报错")
    void missingAliasBeforeJoinKeyword() {
        assertThatThrownBy(() -> expander.expand(
            "SELECT * FROM {ds:clue_summary} LEFT JOIN t b ON 1=1", DS, USER_ID))
            .isInstanceOf(BizException.class)
            .hasMessage("虚拟表引用必须带唯一别名: {ds:clue_summary} a");
    }

    @Test
    @DisplayName("别名重复 → 拒绝")
    void duplicateAliasRejected() {
        when(datasetMapper.selectByCode("clue_summary")).thenReturn(ds("clue_summary", "SELECT 1"));
        stubNoScope();

        assertThatThrownBy(() -> expander.expand(
            "SELECT * FROM {ds:clue_summary} a JOIN {ds:clue_summary} a ON 1=1", DS, USER_ID))
            .isInstanceOf(BizException.class)
            .hasMessage("别名重复: a");
    }

    @Test
    @DisplayName("自关联: 同数据集两次引用不同别名 → 两次展开 (Review Focus 5)")
    void selfJoinExpandsBothRefs() {
        when(datasetMapper.selectByCode("clue_summary")).thenReturn(ds("clue_summary", "SELECT 1 AS v"));
        stubNoScope();

        DatasetRefExpander.Expanded out = expander.expand(
            "SELECT * FROM {ds:clue_summary} a JOIN {ds:clue_summary} b ON a.v = b.v", DS, USER_ID);

        assertThat(out.sql())
            .contains("FROM (SELECT 1 AS v) a JOIN (SELECT 1 AS v) b")
            .doesNotContain("{ds:");
        verify(sqlExecutor).validateSelectOnlySql(DS, out.sql());
    }

    @Test
    @DisplayName("数据集 SQL 内嵌套 {ds:} → 拒绝")
    void nestedRefInDatasetSqlRejected() {
        when(datasetMapper.selectByCode("clue_summary"))
            .thenReturn(ds("clue_summary", "SELECT * FROM {ds:other} z"));

        assertThatThrownBy(() -> expander.expand("SELECT * FROM {ds:clue_summary} a", DS, USER_ID))
            .isInstanceOf(BizException.class)
            .hasMessage("数据集[欠薪汇总]的SQL不允许嵌套引用虚拟表");
    }

    @Test
    @DisplayName("{ds: 未闭合 → 报行号")
    void unclosedRefReportsLine() {
        assertThatThrownBy(() -> expander.expand("SELECT 1\nFROM {ds:clue_summary", DS, USER_ID))
            .isInstanceOf(BizException.class)
            .hasMessageContaining("第2行: {ds: 未正确闭合");
    }

    @Test
    @DisplayName("空编码 {ds:} → 格式错误")
    void emptyCodeRejected() {
        assertThatThrownBy(() -> expander.expand("SELECT * FROM {ds:} a", DS, USER_ID))
            .isInstanceOf(BizException.class)
            .hasMessage("虚拟表引用格式错误，应为 {ds:数据集编码}");
    }

    @Test
    @DisplayName("#{} 参数占位符与 {ds:} 混用, 参数原样保留 (Review Focus 5)")
    void placeholdersPreservedAlongsideRefs() {
        when(datasetMapper.selectByCode("clue_summary")).thenReturn(ds("clue_summary", "SELECT 1"));
        stubNoScope();

        DatasetRefExpander.Expanded out = expander.expand(
            "SELECT * FROM {ds:clue_summary} a WHERE a.x = #{p1}", DS, USER_ID);

        assertThat(out.sql()).contains("(SELECT 1) a").contains("a.x = #{p1}");
    }

    @Test
    @DisplayName("展开后 select-only 终检失败 → 透传 BizException")
    void selectOnlyViolationPropagates() {
        when(datasetMapper.selectByCode("clue_summary")).thenReturn(ds("clue_summary", "SELECT 1"));
        stubNoScope();
        doThrow(new BizException("只允许执行 SELECT 语句"))
            .when(sqlExecutor).validateSelectOnlySql(anyLong(), anyString());

        assertThatThrownBy(() -> expander.expand("DELETE FROM {ds:clue_summary} a", DS, USER_ID))
            .isInstanceOf(BizException.class)
            .hasMessageContaining("SELECT");
    }

    // ===== 方言感知的 AS 别名 (用户裁定 #1: 报表设计选了数据源, 展开时须感知 dbType) =====

    @Test
    @DisplayName("AS 别名: 支持 AS 的方言(PG)接受, 并归一化为全方言安全的无 AS 输出")
    void asAliasAcceptedAndNormalizedOnPostgres() {
        when(datasourceMapper.selectById(DS)).thenReturn(datasource("postgresql"));
        when(datasetMapper.selectByCode("clue_summary")).thenReturn(ds("clue_summary", "SELECT a FROM t1"));
        stubNoScope();

        DatasetRefExpander.Expanded out = expander.expand(
            "SELECT a.a FROM {ds:clue_summary} AS a WHERE a.x = 1", DS, USER_ID);

        assertThat(out.sql())
            .contains("FROM (SELECT a FROM t1) a WHERE")
            .doesNotContain(") AS")
            .doesNotContain("{ds:");
    }

    @Test
    @DisplayName("AS 别名: Oracle 数据源拒绝并给出去 AS 的中文引导 (方言感知)")
    void asAliasRejectedOnOracle() {
        when(datasourceMapper.selectById(DS)).thenReturn(datasource("oracle"));

        assertThatThrownBy(() -> expander.expand(
            "SELECT a.a FROM {ds:clue_summary} AS a", DS, USER_ID))
            .isInstanceOf(BizException.class)
            .hasMessage("Oracle 数据源不支持表别名 AS，请去掉 AS: {ds:clue_summary} a");
    }

    @Test
    @DisplayName("AS 后没跟别名 → 按缺别名报错")
    void asWithoutAliasRejected() {
        assertThatThrownBy(() -> expander.expand("SELECT 1 FROM {ds:clue_summary} AS", DS, USER_ID))
            .isInstanceOf(BizException.class)
            .hasMessage("虚拟表引用必须带唯一别名: {ds:clue_summary} a");
    }

    @Test
    @DisplayName("AS 但数据源不可识别 → 拒绝(fail-closed, 同去 AS 引导)")
    void asWithUnknownDatasourceRejected() {
        when(datasourceMapper.selectById(DS)).thenReturn(null);

        assertThatThrownBy(() -> expander.expand(
            "SELECT 1 FROM {ds:clue_summary} AS a", DS, USER_ID))
            .isInstanceOf(BizException.class)
            .hasMessage("无法识别数据源类型，不支持表别名 AS，请去掉 AS: {ds:clue_summary} a");
    }
}
