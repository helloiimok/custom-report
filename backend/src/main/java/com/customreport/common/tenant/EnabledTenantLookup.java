/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.common.tenant;

import java.util.List;

/**
 * 共享的已启用租户查询端口。
 *
 * <p>认证与安全过滤器只依赖本接口和 {@link TenantDescriptor}，不直接引用增强的
 * 租户模块。实现读取共享表 {@code sys_tenant}，因此社区与完整渠道都可用。</p>
 */
public interface EnabledTenantLookup {

    /** 按租户 ID 解析已启用租户，不存在或停用抛 403。 */
    TenantDescriptor requireEnabled(long tenantId);

    /** 按租户编码解析已启用租户；空白编码回退到默认租户。 */
    TenantDescriptor requireEnabled(String tenantCode);

    /** 按稳定 ID 顺序返回全部启用租户，供后台任务遍历。 */
    List<TenantDescriptor> listEnabled();
}
