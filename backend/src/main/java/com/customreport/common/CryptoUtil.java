/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.common;

import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.security.Security;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 国密 SM4 对称加密工具。
 * 算法：SM4/CBC/PKCS7Padding，密钥 128-bit，IV 128-bit 随机。
 * 当前密文格式：SM4:v2:keyId:base64(iv || ciphertext)，keyId 用于选择解密密钥。
 * 历史密文格式：SM4:base64(iv || ciphertext)，仅用于迁移期解密。
 *
 * <p>新数据始终使用 active 密钥加密；previous 密钥只能解密，不能用于写入。
 * 历史无版本密文会依次尝试 active 与 previous 密钥，以兼容密钥切换后的部署。</p>
 */
@Slf4j
@Component
public class CryptoUtil {

    private static final String PROVIDER = BouncyCastleProvider.PROVIDER_NAME;
    private static final String ALGO = "SM4";
    private static final String TRANSFORM = "SM4/CBC/PKCS7Padding";
    private static final String LEGACY_PREFIX = "SM4:";
    private static final String VERSIONED_PREFIX = "SM4:v2:";
    private static final int KEY_LEN = 16;   // 128 bits
    private static final int IV_LEN = 16;    // 128 bits (SM4 分组大小)
    private static final Pattern KEY_ID_PATTERN = Pattern.compile("[A-Za-z0-9._-]{1,64}");

    @Value("${crypto.secret}")
    private String secret;

    @Value("${crypto.key-id:primary}")
    private String activeKeyId;

    @Value("${crypto.previous-secrets:}")
    private String previousSecrets;

    @Value("${crypto.previous-key-ids:}")
    private String previousKeyIds;

    private SecretKey activeKey;
    private Map<String, SecretKey> decryptionKeys;
    private final SecureRandom random = new SecureRandom();

    @PostConstruct
    public void init() {
        if (Security.getProvider(PROVIDER) == null) {
            Security.addProvider(new BouncyCastleProvider());
        }
        SecretPolicy.requireSecret("CRYPTO_SECRET", secret, SecretPolicy.MIN_SECRET_LENGTH);
        String normalizedKeyId = normalizeKeyId(activeKeyId, "crypto.key-id");

        Map<String, SecretKey> keys = new LinkedHashMap<>();
        activeKey = deriveKey(secret);
        keys.put(normalizedKeyId, activeKey);

        List<String> oldSecrets = splitConfiguredValues(previousSecrets);
        List<String> oldKeyIds = splitConfiguredValues(previousKeyIds);
        if (oldSecrets.size() != oldKeyIds.size()) {
            throw new IllegalStateException(
                "CRYPTO_PREVIOUS_SECRETS 与 CRYPTO_PREVIOUS_KEY_IDS 数量必须一致");
        }
        for (int i = 0; i < oldSecrets.size(); i++) {
            String oldSecret = SecretPolicy.requireDecryptionSecret(
                "CRYPTO_PREVIOUS_SECRETS[" + i + "]", oldSecrets.get(i),
                SecretPolicy.MIN_SECRET_LENGTH);
            String oldKeyId = normalizeKeyId(
                oldKeyIds.get(i), "CRYPTO_PREVIOUS_KEY_IDS[" + i + "]");
            if (keys.putIfAbsent(oldKeyId, deriveKey(oldSecret)) != null) {
                throw new IllegalStateException("历史加密密钥 ID 重复: " + oldKeyId);
            }
            warnIfWeakDecryptionSecret(i, oldKeyId, oldSecret);
        }
        this.activeKeyId = normalizedKeyId;
        this.decryptionKeys = Collections.unmodifiableMap(new LinkedHashMap<>(keys));
        log.info("CryptoUtil 初始化完成，算法: {}，activeKeyId: {}，可用解密密钥数: {}",
            TRANSFORM, this.activeKeyId, decryptionKeys.size());
    }

    public String encrypt(String plain) {
        if (plain == null) return null;
        try {
            byte[] iv = new byte[IV_LEN];
            random.nextBytes(iv);
            Cipher cipher = Cipher.getInstance(TRANSFORM, PROVIDER);
            cipher.init(Cipher.ENCRYPT_MODE, activeKey, new IvParameterSpec(iv));
            byte[] ct = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            byte[] out = new byte[IV_LEN + ct.length];
            System.arraycopy(iv, 0, out, 0, IV_LEN);
            System.arraycopy(ct, 0, out, IV_LEN, ct.length);
            return VERSIONED_PREFIX + activeKeyId + ":"
                + Base64.getEncoder().encodeToString(out);
        } catch (Exception e) {
            throw new BizException("SM4 加密失败: " + e.getMessage());
        }
    }

    public String decrypt(String enc) {
        if (enc == null) return null;
        if (!enc.startsWith(LEGACY_PREFIX)) {
            log.warn("非 SM4 格式密文，跳过解密");
            return null;
        }
        try {
            KeyVersion keyVersion = resolveKeyVersion(enc);
            if (keyVersion == null) {
                log.warn("未知或缺失的加密密钥版本，拒绝解密");
                return null;
            }
            byte[] all = Base64.getDecoder().decode(keyVersion.payload());
            if (all.length <= IV_LEN) {
                return null;
            }
            byte[] iv = new byte[IV_LEN];
            byte[] ct = new byte[all.length - IV_LEN];
            System.arraycopy(all, 0, iv, 0, IV_LEN);
            System.arraycopy(all, IV_LEN, ct, 0, ct.length);

            if (!keyVersion.keyId().isEmpty()) {
                SecretKey key = decryptionKeys.get(keyVersion.keyId());
                if (key == null) {
                    log.warn("当前配置不包含密文所需密钥版本");
                    return null;
                }
                return decryptWithKey(key, iv, ct);
            }

            // v1 没有 keyId，按 active 优先顺序尝试全部可用密钥。
            for (SecretKey key : decryptionKeys.values()) {
                try {
                    return decryptWithKey(key, iv, ct);
                } catch (Exception ignored) {
                    // 继续尝试下一把历史密钥；不得记录密文或密钥信息。
                }
            }
            log.warn("历史密文无法由当前配置的任何密钥解密");
            return null;
        } catch (Exception e) {
            log.warn("SM4 解密失败，密文格式或内容无效");
            return null;
        }
    }

    public String activeKeyId() {
        return activeKeyId;
    }

    /** 是否需要迁移到 active 密钥。 */
    public boolean needsRotation(String enc) {
        if (enc == null || enc.isBlank()) return false;
        KeyVersion version = resolveKeyVersion(enc);
        return version == null || !activeKeyId.equals(version.keyId());
    }

    /** 仅用于部署级诊断：密文是否可由当前配置的任一密钥解密，不返回明文。 */
    public boolean canDecrypt(String enc) {
        if (enc == null || enc.isBlank()) return false;
        return decrypt(enc) != null;
    }

    /** 只用于迁移脚本/测试的可审计预检，不返回任何明文。 */
    public Map<String, Object> migrationStatus() {
        return Map.of(
            "activeKeyId", activeKeyId,
            "decryptionKeyCount", decryptionKeys.size()
        );
    }

    private SecretKey deriveKey(String value) {
        // 保留旧版本“UTF-8 前 16 字节”的派生规则，确保现有密文可迁移。
        byte[] src = value.getBytes(StandardCharsets.UTF_8);
        byte[] keyBytes = new byte[KEY_LEN];
        System.arraycopy(src, 0, keyBytes, 0, Math.min(src.length, KEY_LEN));
        return new SecretKeySpec(keyBytes, ALGO);
    }

    private String decryptWithKey(SecretKey key, byte[] iv, byte[] ciphertext) throws Exception {
        Cipher cipher = Cipher.getInstance(TRANSFORM, PROVIDER);
        cipher.init(Cipher.DECRYPT_MODE, key, new IvParameterSpec(iv));
        return new String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8);
    }

    private KeyVersion resolveKeyVersion(String enc) {
        if (!enc.startsWith(LEGACY_PREFIX)) return null;
        if (enc.startsWith(VERSIONED_PREFIX)) {
            String rest = enc.substring(VERSIONED_PREFIX.length());
            int separator = rest.indexOf(':');
            if (separator <= 0 || separator == rest.length() - 1) return null;
            String keyId = rest.substring(0, separator);
            if (!KEY_ID_PATTERN.matcher(keyId).matches()) return null;
            return new KeyVersion(keyId, rest.substring(separator + 1));
        }
        // 空 keyId 表示 v1 密文，需要按 active 优先级逐把密钥回退尝试。
        return new KeyVersion("", enc.substring(LEGACY_PREFIX.length()));
    }

    private String normalizeKeyId(String value, String propertyName) {
        if (value == null || value.isBlank() || !KEY_ID_PATTERN.matcher(value.trim()).matches()) {
            throw new IllegalStateException(
                propertyName + " 必须是 1-64 位字母、数字、点、下划线或连字符");
        }
        return value.trim();
    }

    private List<String> splitConfiguredValues(String value) {
        List<String> values = new ArrayList<>();
        if (value == null || value.isBlank()) return values;
        for (String item : value.split(",")) {
            if (!item.isBlank()) values.add(item.trim());
        }
        return values;
    }

    private void warnIfWeakDecryptionSecret(int index, String keyId, String value) {
        try {
            SecretPolicy.requireSecret(
                "CRYPTO_PREVIOUS_SECRETS[" + index + "]",
                value,
                SecretPolicy.MIN_SECRET_LENGTH);
        } catch (IllegalStateException ignored) {
            log.warn("历史解密密钥强度不足，仅允许用于迁移解密，完成全量轮换后必须移除: keyId={}",
                keyId);
        }
    }

    private record KeyVersion(String keyId, String payload) {
    }
}
