/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.license;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 授权相关配置，对应 application.yml 的 license.* 节点。
 */
@Data
@Component
@ConfigurationProperties(prefix = "license")
public class LicenseProperties {

    /**
     * 是否强制校验授权。
     * <p>
     * 默认 true：没有合法授权文件时商业功能不可用（对外发布的默认行为）。
     * 开发环境在 application-dev.yml 里置为 false，方便本地调试全功能。
     */
    private boolean enforce = true;

    /**
     * 允许关闭授权强校验时的来源地址。
     * <p>
     * 即使显式使用 dev profile，非本机请求仍会 fail-closed。
     */
    private String devLoopbackAddresses = "127.0.0.1,::1,0:0:0:0:0:0:0:1";

    /** 授权文件路径，支持 classpath: 前缀 */
    private String file = "classpath:license.key";

    /** 验签公钥（X.509 SubjectPublicKeyInfo 的 Base64）。留空表示未配置，等同社区版。 */
    private String publicKey = "";

    /** 公钥文件路径，优先级低于 publicKey，便于把公钥单独放文件 */
    private String publicKeyFile = "";
}
