/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.common;

/**
 * 字段脱敏类型。
 * <p>
 * NONE    - 不脱敏 (用于临时关闭某列的脱敏)
 * MOBILE  - 手机号: 138****1234
 * IDCARD  - 身份证: 110101********1234 (前 6 + 后 4)
 * BANKCARD - 银行卡: 6222 **** **** 1234 (前 4 + 后 4, 中间空格分组)
 * NAME    - 姓名: 张* (2 字) / 张*三 (3 字) / 欧阳** (4 字及以上)
 * EMAIL   - 邮箱: a***@example.com
 * ALL     - 全隐藏: ******
 * CUSTOM  - 自定义: mask_rule 格式 '3,4' = 保留前 3 后 4, 中间 *
 */
public enum MaskType {
    NONE, MOBILE, IDCARD, BANKCARD, NAME, EMAIL, ALL, CUSTOM;

    public static MaskType parse(String s) {
        if (s == null || s.isBlank()) return NONE;
        try { return MaskType.valueOf(s.trim().toUpperCase()); }
        catch (IllegalArgumentException e) { return NONE; }
    }
}
