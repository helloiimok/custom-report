/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.license;

import java.util.Locale;

/**
 * 授权档位。COMMUNITY 不需要授权文件，其余档位由 license.key 载明。
 */
public enum LicenseEdition {

    /** 社区版：AGPL-3.0，不启用任何商业功能 */
    COMMUNITY("社区版"),

    /** 标准版：单一法人自用 */
    STANDARD("标准版"),

    /** 企业版：多环境 / 集团 */
    ENTERPRISE("企业版"),

    /** OEM / 白牌版：允许对外再分发 */
    OEM("OEM 白牌版");

    private final String label;

    LicenseEdition(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    /** 是否允许把本软件集成进自有产品对外再分发 */
    public boolean allowsRedistribution() {
        return this == OEM;
    }

    /** 解析档位名，无法识别时回落到 COMMUNITY（安全侧默认）。 */
    public static LicenseEdition parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return COMMUNITY;
        }
        try {
            return valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return COMMUNITY;
        }
    }
}
