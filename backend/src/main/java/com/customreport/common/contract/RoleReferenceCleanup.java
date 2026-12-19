/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.common.contract;

/** 在删除角色的同一事务中清理渠道持有的角色引用。 */
public interface RoleReferenceCleanup {
    void removeRoleReferences(Long roleId);
}
