package com.customreport.common.contract;

import java.util.Map;

/** 社区 Dataset 查询可选的受控资产解析能力。 */
public interface AssetDatasetQueryService {

    AssetDatasetPlan renderAssetDatasetSql(Long datasetId);

    /** 资产查询 SQL 与必须由调用方保留的内部绑定参数。 */
    record AssetDatasetPlan(String sql, Map<String, Object> params) {}
}
