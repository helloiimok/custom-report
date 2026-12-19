/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.common;

import lombok.extern.slf4j.Slf4j;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.security.Security;
import java.util.Base64;

/**
 * SM4 加密工具类
 * 用于请求/响应数据加密，防止 F12 查看明文
 */
@Slf4j
@Component
public class SM4Util {

    private static final String ALGORITHM = "SM4";
    private static final String TRANSFORMATION = "SM4/GCM/NoPadding";
    private static final int GCM_TAG_LENGTH = 128;
    private static final int GCM_IV_LENGTH = 12;

    @Value("${encryption.sm4.key:}")
    private String sm4Key;

    @Value("${encryption.sm4.enabled:false}")
    private boolean enabled;

    private static final SecureRandom RANDOM = new SecureRandom();

    static {
        if (Security.getProvider("BC") == null) {
            Security.addProvider(new BouncyCastleProvider());
        }
    }

    @jakarta.annotation.PostConstruct
    public void init() {
        if (enabled) {
            SecretPolicy.requireSecret("encryption.sm4.key", sm4Key, SecretPolicy.MIN_SECRET_LENGTH);
        } else if (sm4Key != null && !sm4Key.isBlank()) {
            SecretPolicy.requireSecret("encryption.sm4.key", sm4Key, SecretPolicy.MIN_SECRET_LENGTH);
        }
    }

    /**
     * 加密字符串
     */
    public String encrypt(String plaintext) {
        if (!enabled || plaintext == null) {
            return plaintext;
        }
        try {
            byte[] keyBytes = sm4Key.getBytes(StandardCharsets.UTF_8);
            byte[] iv = new byte[GCM_IV_LENGTH];
            RANDOM.nextBytes(iv);

            SecretKeySpec keySpec = new SecretKeySpec(keyBytes, ALGORITHM);
            GCMParameterSpec gcmSpec = new GCMParameterSpec(GCM_TAG_LENGTH, iv);

            Cipher cipher = Cipher.getInstance(TRANSFORMATION, "BC");
            cipher.init(Cipher.ENCRYPT_MODE, keySpec, gcmSpec);

            byte[] encrypted = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));

            // 将 IV 和密文拼接：IV + 密文
            byte[] result = new byte[iv.length + encrypted.length];
            System.arraycopy(iv, 0, result, 0, iv.length);
            System.arraycopy(encrypted, 0, result, iv.length, encrypted.length);

            return Base64.getEncoder().encodeToString(result);
        } catch (Exception e) {
            log.error("[SM4] 加密失败: {}", e.getMessage());
            throw new RuntimeException("SM4 加密失败", e);
        }
    }

    /**
     * 解密字符串
     */
    public String decrypt(String ciphertext) {
        if (!enabled || ciphertext == null) {
            return ciphertext;
        }
        try {
            byte[] data = Base64.getDecoder().decode(ciphertext);
            byte[] keyBytes = sm4Key.getBytes(StandardCharsets.UTF_8);

            // 提取 IV 和密文
            byte[] iv = new byte[GCM_IV_LENGTH];
            byte[] encrypted = new byte[data.length - GCM_IV_LENGTH];
            System.arraycopy(data, 0, iv, 0, GCM_IV_LENGTH);
            System.arraycopy(data, GCM_IV_LENGTH, encrypted, 0, encrypted.length);

            SecretKeySpec keySpec = new SecretKeySpec(keyBytes, ALGORITHM);
            GCMParameterSpec gcmSpec = new GCMParameterSpec(GCM_TAG_LENGTH, iv);

            Cipher cipher = Cipher.getInstance(TRANSFORMATION, "BC");
            cipher.init(Cipher.DECRYPT_MODE, keySpec, gcmSpec);

            byte[] decrypted = cipher.doFinal(encrypted);
            return new String(decrypted, StandardCharsets.UTF_8);
        } catch (Exception e) {
            log.error("[SM4] 解密失败: {}", e.getMessage());
            throw new RuntimeException("SM4 解密失败", e);
        }
    }

    /**
     * 检查加密是否启用
     */
    public boolean isEnabled() {
        return enabled;
    }
}
