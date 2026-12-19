/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.license;

import java.util.Locale;

/**
 * 商业功能开关。授权文件里 features 数组的内容即这些 key。
 * <p>
 * 档位划分见 docs/legal/授权模式说明.md，改动前请先看那份文档。
 */
public enum LicenseFeature {

    SCHEDULE("schedule", "调度任务"),
    SUBSCRIPTION("subscription", "报表订阅"),
    ALERT("alert", "预警规则"),
    EMBED("embed", "嵌入集成"),
    OPENAPI("openapi", "Open API 集成"),
    MASK("mask", "字段级脱敏"),
    LINEAGE("lineage", "血缘与影响分析"),
    PRINT("print", "打印模板设计器"),
    EXCEL_TEMPLATE("excel_template", "Excel 模板报表"),
    PUBLISH("publish", "发布中心"),
    DATA_COLLECTION("datacollection", "数据采集"),
    APPROVAL("approval", "审批与请假"),
    SCREEN("screen", "大屏与地理"),
    AI("ai", "AI 辅助功能"),
    IDENTITY("identity", "企业身份与 SCIM"),
    TENANT("tenant", "平台租户运营"),
    NOTIFY("notify", "外部通知");

    private final String key;
    private final String label;

    LicenseFeature(String key, String label) {
        this.key = key;
        this.label = label;
    }

    /** 授权文件里使用的 key */
    public String getKey() {
        return key;
    }

    public String getLabel() {
        return label;
    }

    /** 按 key 解析，无法识别返回 null（未知 key 直接忽略，避免旧版本报错） */
    public static LicenseFeature fromKey(String key) {
        if (key == null) {
            return null;
        }
        String normalized = key.trim().toLowerCase(Locale.ROOT);
        for (LicenseFeature f : values()) {
            if (f.key.equals(normalized)) {
                return f;
            }
        }
        return null;
    }
}
