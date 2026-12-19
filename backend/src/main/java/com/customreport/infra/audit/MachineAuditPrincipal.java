/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.infra.audit;

/** 已认证的机器主体提供可持久化的审计显示名。 */
public interface MachineAuditPrincipal {
    String auditUsername();
}
