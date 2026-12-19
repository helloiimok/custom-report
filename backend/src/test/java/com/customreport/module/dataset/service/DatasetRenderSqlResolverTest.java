/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.dataset.service;

import com.customreport.common.contract.AssetDatasetQueryService;
import com.customreport.common.contract.AssetDatasetQueryService.AssetDatasetPlan;
import com.customreport.module.dataset.entity.ReportDataset;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 渲染侧数据集解析：普通 Dataset 原样返回，采集资产 Dataset 走资产元数据。
 */
class DatasetRenderSqlResolverTest {

    private final AssetDatasetQueryService assetService = mock(AssetDatasetQueryService.class);
    private final DatasetRenderSqlResolver resolver = new DatasetRenderSqlResolver(assetService);

    private static ReportDataset dataset(Long id, String sourceType, String sqlTemplate) {
        ReportDataset d = new ReportDataset();
        d.setId(id);
        d.setSourceType(sourceType);
        d.setSqlTemplate(sqlTemplate);
        return d;
    }

    @Test
    @DisplayName("普通 Dataset 直接返回 sql_template，不触碰资产服务")
    void plainDatasetReturnsSqlTemplate() {
        DatasetRenderSqlResolver.RenderSql sql =
            resolver.resolve(dataset(7L, null, "SELECT 1"));

        assertThat(sql.sql()).isEqualTo("SELECT 1");
        assertThat(sql.internalParams()).isEmpty();
        verify(assetService, never()).renderAssetDatasetSql(org.mockito.ArgumentMatchers.anyLong());
    }

    @Test
    @DisplayName("采集资产 Dataset 使用资产解析出的真实 SQL 与租户参数")
    void assetDatasetUsesAssetPlan() {
        when(assetService.renderAssetDatasetSql(9L)).thenReturn(
            new AssetDatasetPlan(
                "SELECT business_key FROM dc_collect_x_v001 WHERE tenant_id = #{_dcTenantId}",
                Map.of("_dcTenantId", 1L)));

        DatasetRenderSqlResolver.RenderSql sql =
            resolver.resolve(dataset(9L, DatasetRenderSqlResolver.SOURCE_TYPE_ASSET, "SELECT 1 WHERE 1 = 0"));

        assertThat(sql.sql()).contains("dc_collect_x_v001");
        assertThat(sql.sql()).doesNotContain("1 = 0");
        assertThat(sql.internalParams()).containsEntry("_dcTenantId", 1L);
    }

    @Test
    @DisplayName("内部参数优先：调用方同名参数不得覆盖 _dcTenantId")
    void internalParamsWinOverCaller() {
        Map<String, Object> caller = new LinkedHashMap<>();
        caller.put("_dcTenantId", 999L);
        caller.put("region", "360000000000");

        Map<String, Object> merged = DatasetRenderSqlResolver.mergeParams(caller, Map.of("_dcTenantId", 1L));

        assertThat(merged).containsEntry("_dcTenantId", 1L);
        assertThat(merged).containsEntry("region", "360000000000");
    }

    @Test
    @DisplayName("合并时空参数按空处理，不抛错")
    void mergeHandlesNulls() {
        assertThat(DatasetRenderSqlResolver.mergeParams(null, null)).isEmpty();
        assertThat(DatasetRenderSqlResolver.mergeParams(Map.of("a", 1), null)).containsEntry("a", 1);
    }

    @Test
    @DisplayName("数据集为空时给出明确失败，而不是渲染空结果")
    void nullDatasetRejected() {
        assertThatThrownBy(() -> resolver.resolve(null))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("数据集不能为空");
    }
}
