/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.dataset.service;

import com.customreport.common.contract.AssetDatasetQueryService;
import com.customreport.common.contract.AssetDatasetQueryService.AssetDatasetPlan;
import com.customreport.module.dataset.entity.ReportDataset;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 把数据集归一化为「可执行 SQL + 内部参数」，供打印模板／设计器渲染使用。
 *
 * <p>存在的理由：受控采集资产 Dataset 的 {@code sql_template} 只是占位
 * {@code SELECT 1 WHERE 1 = 0}，真实 SQL 由资产元数据动态拼出。报表执行侧走
 * {@link QueryPlanService} 能正确处理，但渲染侧原先直接执行 {@code sql_template}，
 * 于是绑定采集资产后静默渲染出空数据。判定逻辑收敛到这里，两侧就不会再漂移。</p>
 */
@Component
@RequiredArgsConstructor
public class DatasetRenderSqlResolver {

    /** 受控采集资产 Dataset 的来源类型标记，与 {@code DataCollectionAssetService} 保持一致。 */
    public static final String SOURCE_TYPE_ASSET = "DATA_COLLECTION_ASSET";

    private final AssetDatasetQueryService assetDatasetQueryService;

    /** 归一化后的执行计划。 */
    public record RenderSql(String sql, Map<String, Object> internalParams) {
    }

    /** 解析数据集，返回可直接交给执行器的 SQL 与内部参数。 */
    public RenderSql resolve(ReportDataset dataset) {
        if (dataset == null) {
            throw new IllegalArgumentException("数据集不能为空");
        }
        if (!SOURCE_TYPE_ASSET.equals(dataset.getSourceType())) {
            return new RenderSql(dataset.getSqlTemplate(), Map.of());
        }
        AssetDatasetPlan plan = assetDatasetQueryService.renderAssetDatasetSql(dataset.getId());
        return new RenderSql(plan.sql(),
            plan.params() == null ? Map.of() : new LinkedHashMap<>(plan.params()));
    }

    /**
     * 合并内部参数与调用方参数。
     *
     * <p>内部参数优先：{@code _dcTenantId} 之类的键决定租户边界，
     * 不允许被打印模板的运行参数覆盖，否则等于开了一条跨租户读取的口子。</p>
     */
    public static Map<String, Object> mergeParams(Map<String, Object> callerParams,
                                                  Map<String, Object> internalParams) {
        Map<String, Object> merged = new LinkedHashMap<>();
        if (callerParams != null) {
            merged.putAll(callerParams);
        }
        if (internalParams != null) {
            merged.putAll(internalParams);
        }
        return merged;
    }
}
