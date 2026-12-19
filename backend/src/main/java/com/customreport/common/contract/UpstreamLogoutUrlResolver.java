/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.common.contract;

/** 解析已登录用户的上游退出地址，无可用地址时返回 null。 */
public interface UpstreamLogoutUrlResolver {
    String endSessionUrl(Long userId);
}
