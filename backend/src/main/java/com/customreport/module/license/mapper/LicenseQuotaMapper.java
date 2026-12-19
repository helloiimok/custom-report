/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.license.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface LicenseQuotaMapper {

    /**
     * Serialize quota checks across application instances until the surrounding
     * transaction commits or rolls back.
     */
    @Select("SELECT quota_key FROM license_quota_lock WHERE quota_key = #{quotaKey} FOR UPDATE")
    String lock(@Param("quotaKey") String quotaKey);
}
