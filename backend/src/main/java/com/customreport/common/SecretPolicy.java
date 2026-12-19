/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.common;

import java.util.Locale;
import java.util.Set;

/**
 * 密钥强度策略（等保加固 CR-5/CR-6）
 * 集中管理已知弱密钥黑名单与最小长度要求，供 OpenTokenService / SM4Util / CryptoUtil 共用。
 */
public final class SecretPolicy {

    /** 已知弱密钥黑名单（默认值/示例值，命中即拒绝签发或拒绝启动） */
    public static final Set<String> WEAK_SECRETS = Set.of(
        "0123456789abcdef0123456789abcdef",      // 32B hex 示例
        "0123456789abcdef",                      // 16B hex 示例（SM4 默认）
        "abcdefghijklmnopqrstuvwxyz123456",      // 26 字母 + 数字
        "secret-key-please-change-in-production",
        "changemechangemechangemechangeme",
        "mysecretkeymysecretkeymysecretkey",
        "default-dev-secret-please-change-in-prod-32bytes!",  // 已移除的历史 CryptoUtil 默认值
        "dev-only-sm3-secret-32bytes!!!",                     // 已移除的历史嵌入签名默认值
        "change-me-in-production"
    );

    /** 最小密钥长度（字符） */
    public static final int MIN_SECRET_LENGTH = 16;

    private SecretPolicy() {
    }

    /**
     * 校验通过环境变量注入的运行时密钥。
     * 任何环境（包括 test）都不允许空值、短值或已知占位值。
     */
    public static String requireSecret(String name, String value, int minLength) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(name + " 未设置，应用拒绝启动。请通过环境变量或密钥管理系统注入");
        }
        if (value.length() < minLength) {
            throw new IllegalStateException(name + " 长度不足（当前: " + value.length()
                + "，要求至少: " + minLength + " 字符），应用拒绝启动");
        }
        String normalized = value.trim().toLowerCase(Locale.ROOT);
        if (WEAK_SECRETS.contains(value) || normalized.startsWith("change-me")
            || normalized.contains("please-change") || normalized.startsWith("your-")
            || normalized.startsWith("<")) {
            throw new IllegalStateException(name + " 使用了已知弱密钥或占位值，应用拒绝启动");
        }
        if (value.chars().distinct().count() < 4) {
            throw new IllegalStateException(name + " 字符多样性不足，应用拒绝启动");
        }
        return value;
    }

    /**
     * 校验仅用于解密历史密文的密钥。
     *
     * <p>历史密钥可能已被列入弱密钥名单，但仍是在完成数据轮换前读取旧数据的唯一凭据。
     * 因此这里只要求非空且长度满足 SM4 派生要求，不允许该值用于新数据的 active 加密。</p>
     */
    public static String requireDecryptionSecret(String name, String value, int minLength) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(name + " 未设置，无法解密历史密文");
        }
        if (value.length() < minLength) {
            throw new IllegalStateException(name + " 长度不足（当前: " + value.length()
                + "，要求至少: " + minLength + " 字符），无法解密历史密文");
        }
        return value;
    }
}
