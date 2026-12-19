/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.category;

import com.customreport.common.contract.ReportPermissionStore;
import com.customreport.module.category.mapper.ReportCategoryMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

/** 将社区分类表适配为 shared 权限服务所需的最小端口。 */
@Component
@RequiredArgsConstructor
public class ReportPermissionStoreAdapter implements ReportPermissionStore {
    private final ReportCategoryMapper mapper;

    @Override
    public List<CategoryReference> findAllCategories() {
        return mapper.selectList(null).stream()
                .map(category -> new CategoryReference(category.getId(), category.getParentId()))
                .toList();
    }
}
