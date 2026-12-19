/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.license;

import com.fasterxml.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

/**
 * 授权文件验签。
 * <p>
 * 文件格式：{@code CRPT1.<base64url(payloadJson)>.<base64url(ed25519Signature)>}
 * <p>
 * 只做验签，不需要联网。私钥由签发方离线保管，本类只用公钥。
 */
public final class LicenseVerifier {

    /** 当前支持的授权文件前缀（版本标识） */
    public static final String PREFIX = "CRPT1";

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Base64.Decoder URL_DECODER = Base64.getUrlDecoder();

    private LicenseVerifier() {
    }

    /**
     * 校验授权文件并返回载荷。
     *
     * @throws LicenseException 格式错误、签名不合法、公钥无法解析
     */
    public static LicensePayload verify(String token, PublicKey publicKey) {
        if (token == null || token.isBlank()) {
            throw new LicenseException("授权文件为空");
        }
        if (publicKey == null) {
            throw new LicenseException("未配置验签公钥");
        }

        String trimmed = token.trim();
        String[] parts = trimmed.split("\\.");
        if (parts.length != 3) {
            throw new LicenseException("授权文件格式不正确");
        }
        if (!PREFIX.equals(parts[0])) {
            throw new LicenseException("不支持的授权文件版本: " + parts[0]);
        }

        byte[] payloadBytes;
        byte[] signatureBytes;
        try {
            payloadBytes = URL_DECODER.decode(parts[1]);
            signatureBytes = URL_DECODER.decode(parts[2]);
        } catch (IllegalArgumentException e) {
            throw new LicenseException("授权文件内容无法解码");
        }

        try {
            Signature verifier = Signature.getInstance("Ed25519");
            verifier.initVerify(publicKey);
            verifier.update(payloadBytes);
            if (!verifier.verify(signatureBytes)) {
                throw new LicenseException("授权文件签名校验失败，文件可能被修改过");
            }
        } catch (LicenseException e) {
            throw e;
        } catch (Exception e) {
            throw new LicenseException("授权文件验签异常: " + e.getMessage());
        }

        try {
            return MAPPER.readValue(new String(payloadBytes, StandardCharsets.UTF_8), LicensePayload.class);
        } catch (Exception e) {
            throw new LicenseException("授权文件内容解析失败: " + e.getMessage());
        }
    }

    /** 解析 Base64 编码的 X.509 公钥。 */
    public static PublicKey parsePublicKey(String base64) {
        if (base64 == null || base64.isBlank()) {
            return null;
        }
        try {
            byte[] der = Base64.getDecoder().decode(base64.replaceAll("\\s", ""));
            return KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(der));
        } catch (Exception e) {
            throw new LicenseException("验签公钥无法解析，请检查 license.public-key 配置");
        }
    }
}
