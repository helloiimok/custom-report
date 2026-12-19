/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.dataset.service;

import com.customreport.common.BizException;
import com.customreport.common.contract.AssetDatasetQueryService;
import com.customreport.common.contract.AssetDatasetQueryService.AssetDatasetPlan;
import com.customreport.module.dataset.entity.ReportDataset;
import com.customreport.module.dataset.entity.ReportDatasetField;
import com.customreport.module.dataset.mapper.ReportDatasetFieldMapper;
import com.customreport.module.dataset.mapper.ReportDatasetMapper;
import com.customreport.module.dataset.mapper.ReportMetricMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.core.io.Resource;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** 真实 Dataset 消费者的社区资产拒绝边界及渠道装配回归。 */
class CommunityAssetDatasetBoundaryTest {
    private static final String CHANNEL_MARKER = "classpath:META-INF/customreport/community-channel";
    private static final long DATASET_ID = 7L;
    private static final long USER_ID = 42L;
    private static final String SQL = "SELECT region FROM orders WHERE status = #{status}";
    private static final String PLACEHOLDER_SQL = "SELECT 1 WHERE 1 = 0";
    private static final ResolvedDataScope SCOPE = new ResolvedDataScope(
        List.of(), Map.of("scope_region", "east"), new DataScopeExplanation(
            "RULES", false, List.of(), "UNION", "AND", "", List.of(),
            "region = #{scope_region}", Map.of()));

    private final ReportDatasetMapper datasets = mock(ReportDatasetMapper.class);
    private final ReportDatasetFieldMapper fields = mock(ReportDatasetFieldMapper.class);
    private final ReportMetricMapper metrics = mock(ReportMetricMapper.class);
    private final DataScopeService scopes = mock(DataScopeService.class);

    @Configuration(proxyBeanMethods = false)
    @ComponentScan(basePackages = "com.customreport.module.community", useDefaultFilters = false,
        includeFilters = @ComponentScan.Filter(type = FilterType.ASSIGNABLE_TYPE,
            classes = AssetDatasetQueryService.class))
    static class AssetChannelConfiguration {}

    private ApplicationContextRunner channel(boolean community) {
        return new ApplicationContextRunner()
            .withInitializer(ctx -> ((GenericApplicationContext) ctx).setResourceLoader(new DefaultResourceLoader() {
                @Override
                public Resource getResource(String path) {
                    if (CHANNEL_MARKER.equals(path)) {
                        return community ? new ByteArrayResource(new byte[0])
                            : new org.springframework.core.io.ClassPathResource("missing-community-channel-marker");
                    }
                    return super.getResource(path);
                }
            }))
            .withUserConfiguration(AssetChannelConfiguration.class);
    }

    private ApplicationContextRunner consumers(boolean community) {
        return channel(community)
            .withBean(ReportDatasetMapper.class, () -> datasets)
            .withBean(ReportDatasetFieldMapper.class, () -> fields)
            .withBean(ReportMetricMapper.class, () -> metrics)
            .withBean(DataScopeService.class, () -> scopes)
            .withBean(DatasetRenderSqlResolver.class)
            .withBean(QueryPlanService.class);
    }

    @Test
    void markerRegistersExactlyOneCommunityAssetProvider() {
        channel(true).run(ctx -> assertThat(ctx).hasSingleBean(AssetDatasetQueryService.class));
    }

    @Test
    void ordinarySingleTenantBuildDoesNotRegisterCommunityProvider() {
        channel(false)
            .withPropertyValues("tenant.mode=SINGLE", "community.enabled=true")
            .run(ctx -> assertThat(ctx).doesNotHaveBean(AssetDatasetQueryService.class));
    }

    @Test
    void ordinaryBuildKeepsItsAssetProviderWithoutCommunityBeanConflict() {
        AssetDatasetQueryService fullProvider = id -> new AssetDatasetPlan(
            "SELECT region FROM approved_assets WHERE tenant_id = #{_dcTenantId}",
            Map.of("_dcTenantId", 37L));
        consumers(false).withBean("fullAssetProvider", AssetDatasetQueryService.class, () -> fullProvider)
            .run(ctx -> {
                assertThat(ctx).hasNotFailed().hasSingleBean(AssetDatasetQueryService.class);
                assertThat(ctx.getBean(AssetDatasetQueryService.class)).isSameAs(fullProvider);
                var result = ctx.getBean(DatasetRenderSqlResolver.class)
                    .resolve(dataset("DATA_COLLECTION_ASSET", PLACEHOLDER_SQL));
                assertThat(result.sql()).isEqualTo(
                    "SELECT region FROM approved_assets WHERE tenant_id = #{_dcTenantId}");
                assertThat(result.internalParams()).containsExactlyEntriesOf(Map.of("_dcTenantId", 37L));
            });
    }

    static Stream<Arguments> plainDatasets() {
        return Arrays.stream(QueryPath.values())
            .flatMap(path -> Stream.of(Arguments.of(path, "SQL"), Arguments.of(path, (String) null)));
    }

    @ParameterizedTest(name = "{0}: 普通 Dataset sourceType={1} 正常生成查询")
    @MethodSource("plainDatasets")
    void plainSqlDatasetStillUsesRealConsumers(QueryPath path, String sourceType) {
        ReportDataset dataset = dataset(sourceType, SQL);
        if (path != QueryPath.RENDER) {
            when(datasets.selectById(DATASET_ID)).thenReturn(dataset);
            when(scopes.resolve(DATASET_ID, USER_ID)).thenReturn(SCOPE);
            doCallRealMethod().when(scopes).decorateSql(anyString(), any(ResolvedDataScope.class));
        }
        if (path == QueryPath.AGGREGATE || path == QueryPath.DISTINCT) {
            when(fields.selectByDatasetId(DATASET_ID)).thenReturn(List.of(regionField()));
        }
        consumers(true).run(ctx -> {
            assertThat(ctx).hasNotFailed().hasSingleBean(AssetDatasetQueryService.class);
            if (path == QueryPath.RENDER) {
                var result = ctx.getBean(DatasetRenderSqlResolver.class).resolve(dataset);
                assertThat(result.sql()).isEqualTo(SQL);
                assertThat(result.internalParams()).isEmpty();
                return;
            }
            QueryPlanResult result = path.plan(ctx.getBean(QueryPlanService.class));
            String scopedSql = SQL + " AND region = #{scope_region}";
            String expected = switch (path) {
                case PLAN -> "SELECT * FROM (" + SQL + ") ds WHERE region = #{scope_region}";
                case AGGREGATE -> "SELECT region FROM (" + scopedSql + ") ds GROUP BY region ORDER BY region";
                case DISTINCT -> "SELECT DISTINCT region AS v FROM (" + scopedSql + ") ds ORDER BY region";
                default -> throw new AssertionError(path);
            };
            assertThat(result.getSqlTemplate()).isEqualTo(expected);
            assertThat(result.getDatasourceId()).isEqualTo(100L);
            assertThat(result.getScopeParams()).containsEntry("scope_region", "east");
            if (path != QueryPath.PLAN) {
                assertThat(result.getScopeParams()).containsEntry("status", "ACTIVE");
            }
        });
    }

    @ParameterizedTest(name = "{0}: 资产 Dataset 明确拒绝且不生成占位查询")
    @EnumSource(QueryPath.class)
    void assetDatasetFailsBeforeReturningAnyExecutablePlaceholder(QueryPath path) {
        ReportDataset dataset = dataset("DATA_COLLECTION_ASSET", PLACEHOLDER_SQL);
        if (path != QueryPath.RENDER) {
            when(datasets.selectById(DATASET_ID)).thenReturn(dataset);
        }
        if (path == QueryPath.AGGREGATE || path == QueryPath.DISTINCT) {
            when(fields.selectByDatasetId(DATASET_ID)).thenReturn(List.of(regionField()));
        }
        consumers(true).run(ctx -> {
            assertThat(ctx).hasNotFailed().hasSingleBean(AssetDatasetQueryService.class);
            assertThatThrownBy(() -> {
                if (path == QueryPath.RENDER) {
                    ctx.getBean(DatasetRenderSqlResolver.class).resolve(dataset);
                } else {
                    path.plan(ctx.getBean(QueryPlanService.class));
                }
            }).isInstanceOfSatisfying(BizException.class, error -> {
                assertThat(error.getCode()).isEqualTo(403);
                assertThat(error.getMessage()).contains("社区版", "DATA_COLLECTION_ASSET");
            });
            verifyNoInteractions(scopes, metrics);
        });
    }

    private static ReportDataset dataset(String sourceType, String sql) {
        ReportDataset dataset = new ReportDataset();
        dataset.setId(DATASET_ID);
        dataset.setDatasourceId(100L);
        dataset.setSourceType(sourceType);
        dataset.setSqlTemplate(sql);
        dataset.setStatus(1);
        return dataset;
    }

    private static ReportDatasetField regionField() {
        ReportDatasetField field = new ReportDatasetField();
        field.setFieldName("region");
        field.setFieldType("varchar");
        field.setIsDimension(true);
        field.setIsFilterable(true);
        return field;
    }

    enum QueryPath {
        RENDER, PLAN, AGGREGATE, DISTINCT;

        QueryPlanResult plan(QueryPlanService service) {
            return switch (this) {
                case PLAN -> service.buildPlan(DATASET_ID, List.of(), USER_ID);
                case AGGREGATE -> service.buildAggregatePlan(DATASET_ID, List.of("region"), List.of(),
                    Map.of(), Map.of("status", "ACTIVE"), USER_ID);
                case DISTINCT -> service.buildDistinctPlan(DATASET_ID, "region", Map.of("status", "ACTIVE"), USER_ID);
                default -> throw new AssertionError("渲染路径直接调用 DatasetRenderSqlResolver");
            };
        }
    }
}
