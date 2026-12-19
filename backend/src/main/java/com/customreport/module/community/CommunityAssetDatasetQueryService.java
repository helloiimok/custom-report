/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.community;

import com.customreport.common.BizException;
import com.customreport.common.contract.AssetDatasetQueryService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnResource;
import org.springframework.stereotype.Service;

/** 社区渠道拒绝采集资产 Dataset，避免退回执行占位 SQL。 */
@Service
@ConditionalOnResource(resources = "classpath:META-INF/customreport/community-channel")
public class CommunityAssetDatasetQueryService implements AssetDatasetQueryService {

    @Override
    public AssetDatasetPlan renderAssetDatasetSql(Long datasetId) {
        throw new BizException(403, "社区版不支持 DATA_COLLECTION_ASSET 数据集");
    }
}
