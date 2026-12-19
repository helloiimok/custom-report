/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.dataset.service;

import com.customreport.common.BizException;
import com.customreport.infra.exec.SqlExecutor;
import com.customreport.common.contract.AssetDatasetQueryService;
import com.customreport.common.contract.AssetDatasetQueryService.AssetDatasetPlan;
import com.customreport.module.dataset.entity.ReportDataset;
import com.customreport.module.dataset.entity.ReportDatasetField;
import com.customreport.module.dataset.entity.ReportMetric;
import com.customreport.module.dataset.mapper.ReportDatasetFieldMapper;
import com.customreport.module.dataset.mapper.ReportDatasetMapper;
import com.customreport.module.dataset.mapper.ReportMetricMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * QueryPlanService 单元测试 — Dataset 查询计划构建
 *
 * 覆盖:
 * - buildPlan: Dataset 不存在/已禁用/无指标/有指标
 * - buildSql: 空指标 → SELECT * / 有指标 → 聚合 SELECT / 跨 Dataset 校验
 * - buildMetricExpression: sum/count/avg/min/max/none
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("QueryPlanService — Dataset 查询计划构建")
class QueryPlanServiceTest {

    private static final Long USER_ID = 42L;
    private static final ResolvedDataScope NO_SCOPE = new ResolvedDataScope(
        List.of(), Map.of(), new DataScopeExplanation(
            "NO_RULES", false, List.of("REPORT_ADMIN"), "UNION", "AND",
            "No matching rules", List.of(), "", Map.of()));

    @Mock
    private ReportDatasetMapper datasetMapper;

    @Mock
    private ReportMetricMapper metricMapper;

    @Mock
    private ReportDatasetFieldMapper fieldMapper;

    @Mock
    private DataScopeService dataScopeService;

    @Mock
    private AssetDatasetQueryService dataCollectionAssetService;

    private QueryPlanService service;

    private ReportDataset enabledDataset;
    private ReportDataset disabledDataset;

    @BeforeEach
    void setUp() {
        service = new QueryPlanService(
            datasetMapper, metricMapper, fieldMapper, dataScopeService, dataCollectionAssetService);
        when(dataScopeService.resolve(1L, USER_ID)).thenReturn(NO_SCOPE);
        when(dataScopeService.decorateSql(anyString(), eq(NO_SCOPE)))
            .thenAnswer(invocation -> invocation.getArgument(0));

        enabledDataset = new ReportDataset();
        enabledDataset.setId(1L);
        enabledDataset.setName("测试数据集");
        enabledDataset.setCode("TEST_DS");
        enabledDataset.setDatasourceId(100L);
        enabledDataset.setSqlTemplate("SELECT * FROM orders WHERE status = #{status}");
        enabledDataset.setStatus(1);

        disabledDataset = new ReportDataset();
        disabledDataset.setId(2L);
        disabledDataset.setName("已禁用数据集");
        disabledDataset.setCode("DISABLED_DS");
        disabledDataset.setDatasourceId(200L);
        disabledDataset.setSqlTemplate("SELECT * FROM products");
        disabledDataset.setStatus(0);
    }

    // ==================== buildPlan ====================

    @Nested
    @DisplayName("buildPlan — 主入口")
    class BuildPlanTests {

        @Test
        @DisplayName("Dataset 存在且启用、无指标 → 返回 SELECT * 查询计划")
        void shouldReturnSelectStarWhenNoMetrics() {
            when(datasetMapper.selectById(1L)).thenReturn(enabledDataset);

            QueryPlanResult result = service.buildPlan(1L, null, USER_ID);

            assertThat(result.getSqlTemplate()).isEqualTo(
                "SELECT * FROM (SELECT * FROM orders WHERE status = #{status}) ds");
            assertThat(result.getDatasourceId()).isEqualTo(100L);
        }

        @Test
        @DisplayName("Dataset 存在且启用、有指标 → 返回聚合 SELECT 查询计划")
        void shouldReturnAggregatedSqlWhenMetricsGiven() {
            when(datasetMapper.selectById(1L)).thenReturn(enabledDataset);
            ReportMetric m1 = createMetric(10L, 1L, "total_amount", "amount", "sum");
            ReportMetric m2 = createMetric(11L, 1L, "order_count", "*", "count");
            when(metricMapper.selectBatchIds(List.of(10L, 11L))).thenReturn(List.of(m1, m2));

            QueryPlanResult result = service.buildPlan(1L, List.of(10L, 11L), USER_ID);

            assertThat(result.getSqlTemplate()).isEqualTo(
                "SELECT SUM(amount) AS total_amount, COUNT(*) AS order_count"
                    + " FROM (SELECT * FROM orders WHERE status = #{status}) ds");
            assertThat(result.getDatasourceId()).isEqualTo(100L);
        }

        @Test
        @DisplayName("采集资产聚合查询中内部租户参数不可被数据集参数覆盖")
        void internalTenantParamWinsInAggregatePlan() {
            ReportDataset assetDataset = assetDataset();
            when(datasetMapper.selectById(3L)).thenReturn(assetDataset);
            when(fieldMapper.selectByDatasetId(3L)).thenReturn(List.of(createField("region", "varchar", true, true)));
            when(dataScopeService.resolve(3L, USER_ID)).thenReturn(NO_SCOPE);
            when(dataCollectionAssetService.renderAssetDatasetSql(3L)).thenReturn(new AssetDatasetPlan(
                    "SELECT business_key FROM dc_demo_v001 WHERE tenant_id = #{_dcTenantId}",
                    Map.of("_dcTenantId", 1L)));

            QueryPlanResult result = service.buildAggregatePlan(3L, List.of("region"), List.of(), Map.of(),
                    Map.of("_dcTenantId", 999L), USER_ID);

            assertThat(result.getScopeParams()).containsEntry("_dcTenantId", 1L);
        }

        @Test
        @DisplayName("采集资产去重查询中内部租户参数不可被数据集参数覆盖")
        void internalTenantParamWinsInDistinctPlan() {
            ReportDataset assetDataset = assetDataset();
            when(datasetMapper.selectById(3L)).thenReturn(assetDataset);
            when(fieldMapper.selectByDatasetId(3L)).thenReturn(List.of(createField("region", "varchar", true, true)));
            when(dataScopeService.resolve(3L, USER_ID)).thenReturn(NO_SCOPE);
            when(dataCollectionAssetService.renderAssetDatasetSql(3L)).thenReturn(new AssetDatasetPlan(
                    "SELECT business_key FROM dc_demo_v001 WHERE tenant_id = #{_dcTenantId}",
                    Map.of("_dcTenantId", 1L)));

            QueryPlanResult result = service.buildDistinctPlan(3L, "region",
                    Map.of("_dcTenantId", 999L), USER_ID);

            assertThat(result.getScopeParams()).containsEntry("_dcTenantId", 1L);
        }

        private ReportDataset assetDataset() {
            ReportDataset dataset = new ReportDataset();
            dataset.setId(3L);
            dataset.setDatasourceId(300L);
            dataset.setSqlTemplate("SELECT 1 WHERE 1 = 0");
            dataset.setStatus(1);
            dataset.setSourceType("DATA_COLLECTION_ASSET");
            return dataset;
        }

        @Test
        @DisplayName("Dataset 不存在 → 抛出 BizException")
        void shouldThrowWhenDatasetNotFound() {
            when(datasetMapper.selectById(999L)).thenReturn(null);

            assertThatThrownBy(() -> service.buildPlan(999L, null, USER_ID))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("Dataset 不存在");
        }

        @Test
        @DisplayName("Dataset 已禁用 → 抛出 BizException")
        void shouldThrowWhenDatasetDisabled() {
            when(datasetMapper.selectById(2L)).thenReturn(disabledDataset);

            assertThatThrownBy(() -> service.buildPlan(2L, null, USER_ID))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("已禁用");
        }

        @Test
        @DisplayName("指标为空列表 → 等价于无指标，返回 SELECT *")
        void shouldTreatEmptyMetricIdsAsNoMetrics() {
            when(datasetMapper.selectById(1L)).thenReturn(enabledDataset);

            QueryPlanResult result = service.buildPlan(1L, List.of(), USER_ID);

            assertThat(result.getSqlTemplate()).contains("SELECT *");
        }

        @Test
        @DisplayName("采集资产 Dataset → 使用资产动态 SQL 并携带租户参数")
        void shouldRenderCollectionAssetSql() {
            ReportDataset assetDataset = new ReportDataset();
            assetDataset.setId(3L);
            assetDataset.setName("采集资产");
            assetDataset.setCode("DC_ASSET_MAIN");
            assetDataset.setDatasourceId(300L);
            assetDataset.setSqlTemplate("SELECT 1 WHERE 1 = 0");
            assetDataset.setStatus(1);
            assetDataset.setSourceType("DATA_COLLECTION_ASSET");
            when(datasetMapper.selectById(3L)).thenReturn(assetDataset);
            when(dataScopeService.resolve(3L, USER_ID)).thenReturn(NO_SCOPE);
            when(dataCollectionAssetService.renderAssetDatasetSql(3L))
                .thenReturn(new AssetDatasetPlan(
                    "SELECT business_key FROM dc_demo_v001 WHERE tenant_id = #{_dcTenantId} "
                        + "AND status = 'APPROVED'",
                    Map.of("_dcTenantId", 1L)));

            QueryPlanResult result = service.buildPlan(3L, null, USER_ID);

            assertThat(result.getSqlTemplate())
                .contains("SELECT business_key FROM dc_demo_v001")
                .contains("#{_dcTenantId}");
            assertThat(result.getScopeParams()).containsEntry("_dcTenantId", 1L);
        }
    }

    // ==================== buildSql ====================

    @Nested
    @DisplayName("buildSql — SQL 模板构建")
    class BuildSqlTests {

        @Test
        @DisplayName("无指标 → SELECT * FROM (innerSql) ds")
        void shouldBuildSelectStarWhenNoMetrics() {
            String sql = service.buildSql(enabledDataset, null);
            assertThat(sql).isEqualTo(
                "SELECT * FROM (SELECT * FROM orders WHERE status = #{status}) ds");
        }

        @Test
        @DisplayName("指标不存在 → 抛出 BizException")
        void shouldThrowWhenMetricsNotFound() {
            when(metricMapper.selectBatchIds(List.of(999L))).thenReturn(List.of());

            assertThatThrownBy(() -> service.buildSql(enabledDataset, List.of(999L)))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("指标不存在");
        }

        @Test
        @DisplayName("指标归属不同 Dataset → 抛出 BizException")
        void shouldThrowWhenMetricCrossDataset() {
            ReportMetric crossMetric = createMetric(20L, 999L, "cross", "COUNT(*)", "count");
            when(metricMapper.selectBatchIds(List.of(20L))).thenReturn(List.of(crossMetric));

            assertThatThrownBy(() -> service.buildSql(enabledDataset, List.of(20L)))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("不属于 Dataset");
        }

        @Test
        @DisplayName("多个指标 → 生成带聚合函数的 SELECT")
        void shouldBuildAggregatedSelectWithMultipleMetrics() {
            ReportMetric m1 = createMetric(10L, 1L, "total", "price", "sum");
            ReportMetric m2 = createMetric(11L, 1L, "avg_price", "price", "avg");
            when(metricMapper.selectBatchIds(List.of(10L, 11L))).thenReturn(List.of(m1, m2));

            String sql = service.buildSql(enabledDataset, List.of(10L, 11L));

            assertThat(sql).isEqualTo(
                "SELECT SUM(price) AS total, AVG(price) AS avg_price"
                    + " FROM (SELECT * FROM orders WHERE status = #{status}) ds");
        }
    }

    // ==================== buildMetricExpression ====================

    @Nested
    @DisplayName("buildMetricExpression — 指标表达式构建")
    class BuildMetricExpressionTests {

        @Test
        @DisplayName("sum → SUM(expr)")
        void shouldWrapSum() {
            assertExpression("sum", "amount", "SUM(amount)");
        }

        @Test
        @DisplayName("count → COUNT(expr)")
        void shouldWrapCount() {
            assertExpression("count", "*", "COUNT(*)");
        }

        @Test
        @DisplayName("avg → AVG(expr)")
        void shouldWrapAvg() {
            assertExpression("avg", "price", "AVG(price)");
        }

        @Test
        @DisplayName("min → MIN(expr)")
        void shouldWrapMin() {
            assertExpression("min", "price", "MIN(price)");
        }

        @Test
        @DisplayName("max → MAX(expr)")
        void shouldWrapMax() {
            assertExpression("max", "price", "MAX(price)");
        }

        @Test
        @DisplayName("none → 原样返回")
        void shouldReturnRawWhenNone() {
            assertExpression("none", "price + tax", "price + tax");
        }

        @Test
        @DisplayName("null aggregation → 原样返回")
        void shouldReturnRawWhenAggregationNull() {
            assertExpression(null, "column_a", "column_a");
        }

        @Test
        @DisplayName("聚合函数大小写不敏感 → 统一转大写输出")
        void shouldNormalizeAggregationCase() {
            assertExpression("SUM", "amount", "SUM(amount)");
            assertExpression("Count", "id", "COUNT(id)");
            assertExpression("AVG", "score", "AVG(score)");
        }

        private void assertExpression(String aggregation, String expression, String expected) {
            ReportMetric metric = createMetric(1L, 1L, "m", expression, aggregation);
            assertThat(service.buildMetricExpression(metric)).isEqualTo(expected);
        }
    }

    // ==================== helpers ====================

    @Nested
    @DisplayName("buildAggregatePlan — 大屏聚合查询")
    class BuildAggregatePlanTests {

        @Test
        @DisplayName("维度、指标、筛选组合 → GROUP BY 且筛选值走参数占位")
        void shouldBuildGroupByPlan() {
            when(datasetMapper.selectById(1L)).thenReturn(enabledDataset);
            when(fieldMapper.selectByDatasetId(1L)).thenReturn(List.of(
                createField("region", "varchar", true, true),
                createField("amount", "decimal", false, true)));
            ReportMetric metric = createMetric(10L, 1L, "total", "amount", "sum");
            when(metricMapper.selectBatchIds(List.of(10L))).thenReturn(List.of(metric));

            QueryPlanResult result = service.buildAggregatePlan(
                1L, List.of("region"), List.of(10L), Map.of("region", List.of("华东")), USER_ID);

            assertThat(result.getSqlTemplate()).isEqualTo(
                "SELECT region, SUM(amount) AS total"
                    + " FROM (SELECT * FROM orders WHERE status = #{status}) ds"
                    + " WHERE region IN (#{sf_0})"
                    + " GROUP BY region ORDER BY region");
            assertThat(result.getDatasourceId()).isEqualTo(100L);
            assertThat(result.getScopeParams().get("sf_0")).isInstanceOf(SqlExecutor.RawString.class);
            assertThat(result.getScopeParams()).containsKey("status");
        }

        @Test
        @DisplayName("维度字段不属于数据集 → 拒绝")
        void shouldRejectUnknownDimension() {
            when(datasetMapper.selectById(1L)).thenReturn(enabledDataset);
            when(fieldMapper.selectByDatasetId(1L)).thenReturn(List.of(createField("region", "varchar", true, true)));

            assertThatThrownBy(() -> service.buildAggregatePlan(
                1L, List.of("secret_col"), List.of(), Map.of(), USER_ID))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("不属于该数据集");
        }

        @Test
        @DisplayName("筛选字段不允许筛选 → 拒绝")
        void shouldRejectNonFilterableField() {
            when(datasetMapper.selectById(1L)).thenReturn(enabledDataset);
            when(fieldMapper.selectByDatasetId(1L)).thenReturn(List.of(createField("region", "varchar", true, false)));

            assertThatThrownBy(() -> service.buildAggregatePlan(
                1L, List.of(), List.of(), Map.of("region", List.of("华东")), USER_ID))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("不允许筛选");
        }
    }

    private static ReportMetric createMetric(Long id, Long datasetId, String code,
                                              String expression, String aggregation) {
        ReportMetric m = new ReportMetric();
        m.setId(id);
        m.setDatasetId(datasetId);
        m.setName("m_" + code);
        m.setCode(code);
        m.setExpression(expression);
        m.setAggregation(aggregation);
        m.setStatus(1);
        return m;
    }

    private static ReportDatasetField createField(String name, String type,
                                                  boolean dimension, boolean filterable) {
        ReportDatasetField f = new ReportDatasetField();
        f.setFieldName(name);
        f.setFieldLabel(name);
        f.setFieldType(type);
        f.setIsDimension(dimension);
        f.setIsMeasure(!dimension);
        f.setIsFilterable(filterable);
        return f;
    }
}
