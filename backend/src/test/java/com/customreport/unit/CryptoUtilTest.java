/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.unit;

import com.customreport.common.CryptoUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.assertj.core.api.Assertions.*;

/**
 * CryptoUtil 单元测试 — SM4 加解密
 *
 * 覆盖:
 * - encrypt/decrypt 基本往返
 * - null 输入处理
 * - 非 SM4 前缀解密返回 null
 * - 不同明文长度 (短/长/Unicode)
 * - 版本化密文格式与 keyId
 * - 历史无版本密文对 previous 密钥的回退
 * - decrypt 对篡改密文返回 null (不抛异常)
 */
@DisplayName("CryptoUtil — SM4 加解密")
class CryptoUtilTest {

    private static final String ACTIVE_SECRET = "active-secret-key-for-unit-test-32bytes!";
    private static final String PREVIOUS_SECRET = "previous-secret-for-unit-test-32bytes!";

    private CryptoUtil cryptoUtil;

    @BeforeEach
    void setUp() {
        cryptoUtil = crypto(ACTIVE_SECRET, "active", "", "");
    }

    private CryptoUtil crypto(String secret, String keyId, String oldSecrets, String oldKeyIds) {
        CryptoUtil result = new CryptoUtil();
        ReflectionTestUtils.setField(result, "secret", secret);
        ReflectionTestUtils.setField(result, "activeKeyId", keyId);
        ReflectionTestUtils.setField(result, "previousSecrets", oldSecrets);
        ReflectionTestUtils.setField(result, "previousKeyIds", oldKeyIds);
        result.init();
        return result;
    }

    @Nested
    @DisplayName("启动密钥门禁")
    class SecretGateTests {

        @Test
        @DisplayName("空密钥拒绝启动，不能退化为零填充密钥")
        void rejectsBlankSecret() {
            ReflectionTestUtils.setField(cryptoUtil, "secret", "");
            assertThatThrownBy(() -> cryptoUtil.init())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("CRYPTO_SECRET");
        }

        @Test
        @DisplayName("短密钥拒绝启动")
        void rejectsShortSecret() {
            ReflectionTestUtils.setField(cryptoUtil, "secret", "short-secret");
            assertThatThrownBy(() -> cryptoUtil.init())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("长度不足");
        }

        @Test
        @DisplayName("历史默认密钥拒绝启动")
        void rejectsHistoricalDefaultSecret() {
            ReflectionTestUtils.setField(cryptoUtil, "secret", "default-dev-secret-please-change-in-prod-32bytes!");
            assertThatThrownBy(() -> cryptoUtil.init())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("弱密钥");
        }

        @Test
        @DisplayName("弱历史密钥只能作为 previous 解密，不能作为 active 启动")
        void weakSecretIsOnlyAllowedForDecryption() throws Exception {
            String weakPrevious = "0123456789abcdef0123456789abcdef";
            String legacy = legacyEncrypt(cryptoUtil, weakPrevious, "legacy-password");
            CryptoUtil current = crypto(ACTIVE_SECRET, "active", weakPrevious, "legacy-weak");

            assertThat(current.decrypt(legacy)).isEqualTo("legacy-password");
            assertThatThrownBy(() -> crypto(weakPrevious, "active", "", ""))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("弱密钥");
        }
    }

    @Nested
    @DisplayName("encrypt 加密")
    class EncryptTests {

        @Test
        @DisplayName("基本字符串加密，返回带 active keyId 的 v2 密文")
        void encryptBasicString() {
            String cipherText = cryptoUtil.encrypt("hello world");
            assertThat(cipherText).startsWith("SM4:v2:active:");
            assertThat(cipherText).isNotEqualTo("SM4:hello world");
        }

        @Test
        @DisplayName("null 输入返回 null")
        void encryptNullReturnsNull() {
            assertThat(cryptoUtil.encrypt(null)).isNull();
        }

        @Test
        @DisplayName("空字符串可加密")
        void encryptEmptyString() {
            String cipherText = cryptoUtil.encrypt("");
            assertThat(cipherText).startsWith("SM4:v2:active:");
        }

        @Test
        @DisplayName("Unicode 字符加密")
        void encryptUnicode() {
            String plain = "中文测试 🎉 émojis";
            String cipherText = cryptoUtil.encrypt(plain);
            assertThat(cipherText).startsWith("SM4:v2:active:");
            assertThat(cryptoUtil.decrypt(cipherText)).isEqualTo(plain);
        }

        @Test
        @DisplayName("每次加密产生不同密文 (随机 IV)")
        void encryptProducesDifferentCiphertext() {
            String plain = "same input";
            String c1 = cryptoUtil.encrypt(plain);
            String c2 = cryptoUtil.encrypt(plain);
            // SM4/CBC 使用随机 IV，相同明文应产生不同密文
            assertThat(c1).isNotEqualTo(c2);
        }

        @Test
        @DisplayName("每次加密使用不同随机 IV")
        void encryptionUsesRandomIv() {
            String first = cryptoUtil.encrypt("same input");
            String second = cryptoUtil.encrypt("same input");
            String firstPayload = first.substring(first.lastIndexOf(':') + 1);
            String secondPayload = second.substring(second.lastIndexOf(':') + 1);
            byte[] firstBytes = Base64.getDecoder().decode(firstPayload);
            byte[] secondBytes = Base64.getDecoder().decode(secondPayload);

            assertThat(firstBytes).hasSizeGreaterThan(16);
            assertThat(java.util.Arrays.copyOf(firstBytes, 16))
                .isNotEqualTo(java.util.Arrays.copyOf(secondBytes, 16));
        }
    }

    @Nested
    @DisplayName("decrypt 解密")
    class DecryptTests {

        @Test
        @DisplayName("往返加解密保持原文不变")
        void roundTrip() {
            String plain = "敏感数据密码123!";
            String encrypted = cryptoUtil.encrypt(plain);
            String decrypted = cryptoUtil.decrypt(encrypted);
            assertThat(decrypted).isEqualTo(plain);
        }

        @Test
        @DisplayName("null 输入返回 null")
        void decryptNullReturnsNull() {
            assertThat(cryptoUtil.decrypt(null)).isNull();
        }

        @Test
        @DisplayName("非 SM4 前缀返回 null (不抛异常)")
        void decryptNonSm4PrefixReturnsNull() {
            assertThat(cryptoUtil.decrypt("plaintext")).isNull();
            assertThat(cryptoUtil.decrypt("AES:abc")).isNull();
        }

        @Test
        @DisplayName("篡改的 Base64 内容返回 null (不抛异常)")
        void decryptCorruptedDataReturnsNull() {
            String corrupted = "SM4:v2:active:" + Base64.getEncoder()
                .encodeToString("not-valid-cipher-data-here".getBytes(StandardCharsets.UTF_8));
            assertThat(cryptoUtil.decrypt(corrupted)).isNull();
        }

        @Test
        @DisplayName("长文本加解密")
        void longTextRoundTrip() {
            String longPlain = "A".repeat(10000);
            String encrypted = cryptoUtil.encrypt(longPlain);
            assertThat(cryptoUtil.decrypt(encrypted)).isEqualTo(longPlain);
        }

        @Test
        @DisplayName("历史 v1 密文可使用 previous 密钥解密")
        void legacyCiphertextUsesPreviousKey() throws Exception {
            CryptoUtil previous = crypto(PREVIOUS_SECRET, "previous", "", "");
            String legacy = legacyEncrypt(previous, PREVIOUS_SECRET, "legacy-password");
            CryptoUtil current = crypto(ACTIVE_SECRET, "active", PREVIOUS_SECRET, "previous");

            assertThat(current.decrypt(legacy)).isEqualTo("legacy-password");
            assertThat(current.needsRotation(legacy)).isTrue();
        }

        @Test
        @DisplayName("历史 v1 多密钥回退可命中第二把密钥")
        void legacyCiphertextFallsBackAcrossMultipleKeys() throws Exception {
            String firstSecret = "first-old-secret-for-unit-test-32bytes!";
            String secondSecret = "second-old-secret-for-unit-test-32bytes";
            CryptoUtil previous = crypto(secondSecret, "second", "", "");
            String legacy = legacyEncrypt(previous, secondSecret, "second-password");
            CryptoUtil current = crypto(ACTIVE_SECRET, "active",
                firstSecret + "," + secondSecret, "first,second");

            assertThat(current.decrypt(legacy)).isEqualTo("second-password");
        }

        @Test
        @DisplayName("v2 密文按 keyId 精确选择 previous 密钥")
        void versionedCiphertextUsesExactPreviousKey() {
            CryptoUtil previous = crypto(PREVIOUS_SECRET, "previous", "", "");
            String versioned = previous.encrypt("versioned-password");
            CryptoUtil current = crypto(ACTIVE_SECRET, "active", PREVIOUS_SECRET, "previous");

            assertThat(current.decrypt(versioned)).isEqualTo("versioned-password");
            assertThat(current.needsRotation(versioned)).isTrue();
        }

        @Test
        @DisplayName("未知 keyId 返回 null")
        void unknownKeyIdReturnsNull() {
            String encrypted = cryptoUtil.encrypt("secret");
            String unknown = encrypted.replace("SM4:v2:active:", "SM4:v2:missing:");
            assertThat(cryptoUtil.decrypt(unknown)).isNull();
        }

        @Test
        @DisplayName("当前 active 密文不需要轮换")
        void activeCiphertextDoesNotNeedRotation() {
            assertThat(cryptoUtil.needsRotation(cryptoUtil.encrypt("secret"))).isFalse();
            assertThat(cryptoUtil.needsRotation(null)).isFalse();
            assertThat(cryptoUtil.needsRotation("")).isFalse();
        }

        @Test
        @DisplayName("诊断接口只报告可解密性，不返回明文")
        void canDecryptReportsReadabilityWithoutPlaintext() {
            CryptoUtil previous = crypto(PREVIOUS_SECRET, "previous", "", "");
            String legacy = previous.encrypt("legacy-password");
            CryptoUtil current = crypto(ACTIVE_SECRET, "active", PREVIOUS_SECRET, "previous");

            assertThat(current.canDecrypt(legacy)).isTrue();
            assertThat(current.canDecrypt("SM4:v2:missing:not-base64")).isFalse();
            assertThat(current.canDecrypt(null)).isFalse();
        }

        @Test
        @DisplayName("无法识别的密文需要轮换")
        void invalidCiphertextNeedsRotation() {
            assertThat(cryptoUtil.needsRotation("plaintext")).isTrue();
            assertThat(cryptoUtil.needsRotation("SM4:not-base64")).isTrue();
        }
    }

    @Nested
    @DisplayName("密钥版本配置")
    class KeyVersionConfigTests {

        @Test
        @DisplayName("previous 密钥和 keyId 数量不一致时拒绝启动")
        void rejectsMismatchedPreviousConfiguration() {
            assertThatThrownBy(() -> crypto(ACTIVE_SECRET, "active",
                PREVIOUS_SECRET + "," + PREVIOUS_SECRET, "only-one"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("数量必须一致");
        }

        @Test
        @DisplayName("重复 keyId 拒绝启动")
        void rejectsDuplicateKeyId() {
            assertThatThrownBy(() -> crypto(ACTIVE_SECRET, "active",
                PREVIOUS_SECRET, "active"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("重复");
        }

        @Test
        @DisplayName("迁移状态只返回 keyId 和密钥数量")
        void migrationStatusDoesNotExposeSecrets() {
            CryptoUtil current = crypto(ACTIVE_SECRET, "active", PREVIOUS_SECRET, "previous");
            assertThat(current.migrationStatus())
                .containsEntry("activeKeyId", "active")
                .containsEntry("decryptionKeyCount", 2);
            assertThat(current.migrationStatus().toString())
                .doesNotContain(ACTIVE_SECRET)
                .doesNotContain(PREVIOUS_SECRET);
        }
    }

    private String legacyEncrypt(CryptoUtil source, String secret, String plain) throws Exception {
        byte[] key = new byte[16];
        byte[] src = secret.getBytes(StandardCharsets.UTF_8);
        System.arraycopy(src, 0, key, 0, Math.min(src.length, key.length));
        byte[] iv = new byte[16];
        java.util.Arrays.fill(iv, (byte) 7);
        Cipher cipher = Cipher.getInstance("SM4/CBC/PKCS7Padding", "BC");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "SM4"), new IvParameterSpec(iv));
        byte[] ciphertext = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
        byte[] payload = new byte[iv.length + ciphertext.length];
        System.arraycopy(iv, 0, payload, 0, iv.length);
        System.arraycopy(ciphertext, 0, payload, iv.length, ciphertext.length);
        return "SM4:" + Base64.getEncoder().encodeToString(payload);
    }
}
