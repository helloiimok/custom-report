/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.common.contract;

import java.util.Collection;
import java.util.Set;

/** 管理手工授予的用户角色，保留当前渠道管理的其他角色来源。 */
public interface ManualUserRoleAssignments {
    /** 返回替换手工角色后用户将拥有的生效角色，不写入。 */
    Set<Long> effectiveRoleIds(Long userId, Collection<Long> prospectiveManualRoleIds);

    /** 替换手工角色并使会话失效，返回生效角色集合是否变化。 */
    boolean replaceManualRoles(Long userId, Collection<Long> roleIds);
}
