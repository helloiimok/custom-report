/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.license;

import lombok.Data;

import java.util.List;

/**
 * 授权状态，用于 /api/license/status 返回给前端展示。
 */
@Data
public class LicenseStatus {

    /** 是否处于社区版（无有效授权文件） */
    private boolean community = true;

    /** 授权是否有效（含未到期、机器匹配） */
    private boolean valid;

    /** 档位 key，如 ENTERPRISE */
    private String edition = LicenseEdition.COMMUNITY.name();

    /** 档位中文名 */
    private String editionLabel = LicenseEdition.COMMUNITY.getLabel();

    /** 被许可方 */
    private String licensee;

    /** 授权编号 */
    private String licenseId;

    /** 到期日 yyyy-MM-dd，null 表示永久 */
    private String expiresAt;

    /** 距到期天数，null 表示永久 */
    private Integer daysRemaining;

    /** 已开通的功能 key */
    private List<String> features = List.of();

    /** 数据源上限，-1 不限 */
    private int maxDatasources = -1;

    /** 用户数上限，-1 不限 */
    private int maxUsers = -1;

    /** 当前已占用用户数（包含停用用户，防止停用后绕过席位） */
    private long usersUsed;

    /** 当前已占用数据源数（包含停用数据源，防止停用后绕过席位） */
    private long datasourcesUsed;

    /**
     * 面向使用者的说明。无效时说明原因，有效时提示状态；
     * 接近到期时给出提醒。
     */
    private String message;

    /** 本机机器指纹，供客户申请授权时提供 */
    private String machineFingerprint;
}
