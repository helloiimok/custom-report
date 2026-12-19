/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.license;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

import java.util.List;

/**
 * 授权文件里被签名的载荷。签发工具与本类字段需保持一致。
 * <p>
 * 日期一律用 yyyy-MM-dd 字符串，避免不同环境的时区/序列化差异导致验签失败。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class LicensePayload {

    /** 载荷格式版本 */
    private int v = 1;

    /** 授权编号，例如 CR-2026-0001 */
    private String licenseId;

    /** 被许可方名称 */
    private String licensee;

    /** 档位：STANDARD / ENTERPRISE / OEM */
    private String edition;

    /** 开通的功能 key 列表，见 LicenseFeature */
    private List<String> features;

    /** 数据源数量上限，-1 表示不限 */
    private Integer maxDatasources;

    /** 用户数上限，-1 表示不限 */
    private Integer maxUsers;

    /** 签发日期 yyyy-MM-dd */
    private String issuedAt;

    /** 生效日期 yyyy-MM-dd，可为空表示立即生效 */
    private String notBefore;

    /** 到期日期 yyyy-MM-dd，为空表示永久授权 */
    private String expiresAt;

    /** 机器指纹绑定，形如 sha256:xxxx；为空表示不绑定 */
    private String machineBinding;
}
