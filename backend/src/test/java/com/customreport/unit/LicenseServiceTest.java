/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.unit;

import com.customreport.common.BizException;
import com.customreport.config.RuntimeEnvironment;
import com.customreport.module.license.LicenseEdition;
import com.customreport.module.license.LicenseException;
import com.customreport.module.license.LicenseFeature;
import com.customreport.module.license.LicensePayload;
import com.customreport.module.license.LicenseProperties;
import com.customreport.module.license.LicenseService;
import com.customreport.module.license.LicenseStatus;
import com.customreport.module.license.LicenseVerifier;
import com.customreport.module.license.MachineFingerprint;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.KeyPair;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.time.LocalDate;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 授权模块单元测试：签发-验签闭环、到期/绑定/篡改等边界。
 * 不依赖数据库，也不需要配置文件。
 */
@DisplayName("商业授权模块")
class LicenseServiceTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @AfterEach
    void clearRequestContext() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Nested
    @DisplayName("验签")
    class Verify {

        @Test
        @DisplayName("正常签发的授权可以通过验签并解析出载荷")
        void shouldVerifyValidToken() throws Exception {
            KeyPair pair = newKeyPair();
            String token = issue(pair.getPrivate(), payload(Map.of(
                    "edition", "ENTERPRISE",
                    "licensee", "测试科技有限公司",
                    "expiresAt", LocalDate.now().plusYears(1).toString())));

            LicensePayload parsed = LicenseVerifier.verify(token, pair.getPublic());

            assertThat(parsed.getLicensee()).isEqualTo("测试科技有限公司");
            assertThat(LicenseEdition.parse(parsed.getEdition())).isEqualTo(LicenseEdition.ENTERPRISE);
            assertThat(parsed.getFeatures()).contains("schedule", "embed");
        }

        @Test
        @DisplayName("载荷被篡改后验签失败")
        void shouldRejectTamperedPayload() throws Exception {
            KeyPair pair = newKeyPair();
            String token = issue(pair.getPrivate(), payload(Map.of("expiresAt", "2030-01-01")));

            String[] parts = token.split("\\.");
            String tampered = Base64.getUrlEncoder().withoutPadding().encodeToString(
                    "{\"v\":1,\"edition\":\"OEM\",\"expiresAt\":\"2099-01-01\"}"
                            .getBytes(StandardCharsets.UTF_8));
            String forged = parts[0] + "." + tampered + "." + parts[2];

            assertThatThrownBy(() -> LicenseVerifier.verify(forged, pair.getPublic()))
                    .isInstanceOf(LicenseException.class)
                    .hasMessageContaining("签名校验失败");
        }

        @Test
        @DisplayName("用另一对密钥签发的授权验签失败")
        void shouldRejectTokenFromAnotherKey() throws Exception {
            KeyPair issuer = newKeyPair();
            KeyPair other = newKeyPair();
            String token = issue(issuer.getPrivate(), payload(Map.of("expiresAt", "2030-01-01")));

            assertThatThrownBy(() -> LicenseVerifier.verify(token, other.getPublic()))
                    .isInstanceOf(LicenseException.class)
                    .hasMessageContaining("签名校验失败");
        }

        @Test
        @DisplayName("格式非法直接报错，不抛未捕获异常")
        void shouldRejectMalformedToken() {
            KeyPair pair = newKeyPair();
            assertThatThrownBy(() -> LicenseVerifier.verify("not-a-license", pair.getPublic()))
                    .isInstanceOf(LicenseException.class);
            assertThatThrownBy(() -> LicenseVerifier.verify("XXXX1.aaa.bbb", pair.getPublic()))
                    .isInstanceOf(LicenseException.class)
                    .hasMessageContaining("版本");
        }
    }

    @Nested
    @DisplayName("服务行为")
    class ServiceBehaviour {

        @Test
        @DisplayName("未配置公钥时视为社区版，商业功能被拦截")
        void shouldFallbackToCommunity() {
            LicenseService service = service(new LicenseProperties());

            assertThat(service.isValid()).isFalse();
            assertThat(service.getEdition()).isEqualTo(LicenseEdition.COMMUNITY);
            assertThat(service.hasFeature(LicenseFeature.SCHEDULE)).isFalse();
            assertThatThrownBy(() -> service.requireFeature(LicenseFeature.SCHEDULE))
                    .isInstanceOf(BizException.class)
                    .hasMessageContaining("商业版功能");
        }

        @Test
        @DisplayName("显式 dev profile 且本机访问时放开全部功能")
        void shouldBypassWhenNotEnforcedFromLoopbackInDev() {
            LicenseProperties props = new LicenseProperties();
            props.setEnforce(false);
            LicenseService service = service(props, "dev", "127.0.0.1");

            assertThat(service.hasFeature(LicenseFeature.PUBLISH)).isTrue();
            assertThat(service.isDevelopmentExemptionActive()).isTrue();
            assertThat(service.status().isCommunity()).isTrue();
            assertThat(service.status().getMessage()).contains("开发环境仅对本机访问放开");
        }

        @Test
        @DisplayName("显式 dev profile 但远程访问时 fail-closed")
        void shouldRejectRemoteRequestWhenNotEnforced() {
            LicenseProperties props = new LicenseProperties();
            props.setEnforce(false);
            LicenseService service = service(props, "dev", "203.0.113.10");

            assertThat(service.hasFeature(LicenseFeature.PUBLISH)).isFalse();
            assertThat(service.isDevelopmentExemptionActive()).isFalse();
            assertThatThrownBy(() -> service.requireFeature(LicenseFeature.PUBLISH))
                    .isInstanceOf(BizException.class)
                    .hasMessageContaining("仅允许本机访问");
        }

        @Test
        @DisplayName("显式 dev profile 经可信代理转发远程请求时 fail-closed")
        void shouldRejectForwardedRemoteRequestWhenNotEnforced() {
            LicenseProperties props = new LicenseProperties();
            props.setEnforce(false);
            LicenseService service = service(props, "dev", "127.0.0.1", "203.0.113.10");

            assertThat(service.hasFeature(LicenseFeature.PUBLISH)).isFalse();
            assertThat(service.isDevelopmentExemptionActive()).isFalse();
        }

        @Test
        @DisplayName("没有显式 dev profile 时即使 enforce=false 也 fail-closed")
        void shouldRequireExplicitDevelopmentProfileForBypass() {
            LicenseProperties props = new LicenseProperties();
            props.setEnforce(false);
            LicenseService service = service(props, new MockEnvironment(), "127.0.0.1");

            assertThat(service.hasFeature(LicenseFeature.PUBLISH)).isFalse();
            assertThat(service.isDevelopmentExemptionActive()).isFalse();
        }

        @Test
        @DisplayName("有效授权在 prod profile 解锁对应功能")
        void shouldUnlockGrantedFeatureInProd() throws Exception {
            KeyPair pair = newKeyPair();
            String token = issue(pair.getPrivate(), payload(Map.of(
                    "expiresAt", LocalDate.now().plusDays(30).toString(),
                    "features", List.of("publish"))));

            LicenseService service = service(licensedProperties(pair.getPublic(), token), "prod", "203.0.113.10");

            assertThat(service.hasFeature(LicenseFeature.PUBLISH)).isTrue();
            assertThat(service.isDevelopmentExemptionActive()).isFalse();
        }

        @Test
        @DisplayName("有效授权解锁对应功能，未开通的功能仍被拦截")
        void shouldUnlockOnlyGrantedFeatures() throws Exception {
            KeyPair pair = newKeyPair();
            String token = issue(pair.getPrivate(), payload(Map.of(
                    "edition", "ENTERPRISE",
                    "licensee", "某某公司",
                    "expiresAt", LocalDate.now().plusDays(100).toString(),
                    "features", List.of("schedule", "embed"))));

            LicenseService service = service(licensedProperties(pair.getPublic(), token));

            assertThat(service.isValid()).isTrue();
            assertThat(service.hasFeature(LicenseFeature.SCHEDULE)).isTrue();
            assertThat(service.hasFeature(LicenseFeature.EMBED)).isTrue();
            assertThat(service.hasFeature(LicenseFeature.LINEAGE)).isFalse();

            LicenseStatus status = service.status();
            assertThat(status.getEditionLabel()).isEqualTo("企业版");
            assertThat(status.getLicensee()).isEqualTo("某某公司");
            assertThat(status.getFeatures()).containsExactlyInAnyOrder("embed", "schedule");
            assertThat(status.getDaysRemaining()).isEqualTo(100);
        }

        @Test
        @DisplayName("组合功能授权要求每个 key 都显式开通")
        void shouldRequireEveryFeatureInCombination() throws Exception {
            KeyPair pair = newKeyPair();
            String token = issue(pair.getPrivate(), payload(Map.of(
                    "features", List.of("datacollection"))));
            LicenseService service = service(licensedProperties(pair.getPublic(), token));

            assertThatThrownBy(() -> service.requireFeatures(
                    LicenseFeature.DATA_COLLECTION, LicenseFeature.APPROVAL))
                    .isInstanceOf(BizException.class)
                    .hasMessageContaining("审批与请假");
        }

        @Test
        @DisplayName("组合功能授权在同一许可证全部开通时放行")
        void shouldAllowCombinationWhenEveryFeatureIsGranted() throws Exception {
            KeyPair pair = newKeyPair();
            String token = issue(pair.getPrivate(), payload(Map.of(
                    "features", List.of("datacollection", "approval"))));
            LicenseService service = service(licensedProperties(pair.getPublic(), token));

            service.requireFeatures(LicenseFeature.DATA_COLLECTION, LicenseFeature.APPROVAL);
        }

        @Test
        @DisplayName("有效授权状态保留用户和数据源配额")
        void shouldExposeLicensedQuotas() throws Exception {
            KeyPair pair = newKeyPair();
            String token = issue(pair.getPrivate(), payload(Map.of(
                "maxUsers", 8,
                "maxDatasources", 3)));

            LicenseStatus status = service(licensedProperties(pair.getPublic(), token)).status();

            assertThat(status.getMaxUsers()).isEqualTo(8);
            assertThat(status.getMaxDatasources()).isEqualTo(3);
        }

        @Test
        @DisplayName("社区版状态保留不限配额语义")
        void shouldKeepUnlimitedQuotaForCommunityEdition() {
            LicenseStatus status = service(new LicenseProperties()).status();

            assertThat(status.getMaxUsers()).isEqualTo(-1);
            assertThat(status.getMaxDatasources()).isEqualTo(-1);
        }

        @Test
        @DisplayName("旧版授权未声明配额时状态显示不限")
        void shouldTreatMissingQuotaAsUnlimitedInStatus() throws Exception {
            KeyPair pair = newKeyPair();
            Map<String, Object> body = payload(Map.of());
            body.remove("maxUsers");
            body.remove("maxDatasources");
            String token = issue(pair.getPrivate(), body);

            LicenseStatus status = service(licensedProperties(pair.getPublic(), token)).status();

            assertThat(status.isValid()).isTrue();
            assertThat(status.getMaxUsers()).isEqualTo(-1);
            assertThat(status.getMaxDatasources()).isEqualTo(-1);
        }

        @Test
        @DisplayName("替换授权文件后 reload 立即更新配额")
        void shouldReloadQuotasFromReplacedLicenseFile() throws Exception {
            KeyPair pair = newKeyPair();
            Path file = Files.createTempFile("license-reload", ".key");
            file.toFile().deleteOnExit();
            Files.writeString(file, issue(pair.getPrivate(), payload(Map.of(
                "maxUsers", 8,
                "maxDatasources", 3))), StandardCharsets.UTF_8);

            LicenseProperties props = new LicenseProperties();
            props.setEnforce(true);
            props.setFile(file.toAbsolutePath().toString());
            props.setPublicKey(Base64.getEncoder().encodeToString(pair.getPublic().getEncoded()));
            LicenseService service = service(props);

            assertThat(service.status().getMaxUsers()).isEqualTo(8);
            assertThat(service.status().getMaxDatasources()).isEqualTo(3);

            Files.writeString(file, issue(pair.getPrivate(), payload(Map.of(
                "maxUsers", 12,
                "maxDatasources", 5))), StandardCharsets.UTF_8);
            service.reload();

            assertThat(service.status().getMaxUsers()).isEqualTo(12);
            assertThat(service.status().getMaxDatasources()).isEqualTo(5);
        }

        @Test
        @DisplayName("重载失败关闭功能但保留最近一次可信配额，合法重载后原子替换")
        void shouldRetainTrustedQuotaWhenReloadFailsAndReplaceOnRecovery() throws Exception {
            KeyPair pair = newKeyPair();
            Path file = Files.createTempFile("license-atomic-reload", ".key");
            file.toFile().deleteOnExit();
            Files.writeString(file, issue(pair.getPrivate(), payload(Map.of(
                    "features", List.of("schedule"), "maxUsers", 8))), StandardCharsets.UTF_8);

            LicenseProperties props = new LicenseProperties();
            props.setEnforce(true);
            props.setFile(file.toAbsolutePath().toString());
            props.setPublicKey(Base64.getEncoder().encodeToString(pair.getPublic().getEncoded()));
            LicenseService service = service(props);

            assertThat(service.hasFeature(LicenseFeature.SCHEDULE)).isTrue();
            assertThat(service.getQuotaPayload().getMaxUsers()).isEqualTo(8);

            Files.writeString(file, "invalid-license", StandardCharsets.UTF_8);
            service.reload();

            assertThat(service.hasFeature(LicenseFeature.SCHEDULE)).isFalse();
            assertThat(service.getQuotaPayload().getMaxUsers()).isEqualTo(8);

            Files.writeString(file, issue(pair.getPrivate(), payload(Map.of(
                    "features", List.of("embed"), "maxUsers", 12))), StandardCharsets.UTF_8);
            service.reload();

            assertThat(service.hasFeature(LicenseFeature.SCHEDULE)).isFalse();
            assertThat(service.hasFeature(LicenseFeature.EMBED)).isTrue();
            assertThat(service.getQuotaPayload().getMaxUsers()).isEqualTo(12);
        }

        @Test
        @DisplayName("并发读取和重载始终观察到同一授权快照")
        void shouldPublishLicenseStateAtomicallyDuringConcurrentReloads() throws Exception {
            KeyPair pair = newKeyPair();
            String scheduleLicense = issue(pair.getPrivate(), payload(Map.of(
                    "features", List.of("schedule"), "maxUsers", 8)));
            String embedLicense = issue(pair.getPrivate(), payload(Map.of(
                    "features", List.of("embed"), "maxUsers", 12)));
            Path file = Files.createTempFile("license-concurrent-reload", ".key");
            file.toFile().deleteOnExit();
            Files.writeString(file, scheduleLicense, StandardCharsets.UTF_8);

            LicenseProperties props = new LicenseProperties();
            props.setEnforce(true);
            props.setFile(file.toAbsolutePath().toString());
            props.setPublicKey(Base64.getEncoder().encodeToString(pair.getPublic().getEncoded()));
            LicenseService service = service(props);
            CountDownLatch start = new CountDownLatch(1);
            ExecutorService executor = Executors.newFixedThreadPool(5);
            try {
                Future<?> reloader = executor.submit(() -> {
                    start.await();
                    for (int i = 0; i < 200; i++) {
                        writeLicenseAtomically(file, i % 2 == 0 ? embedLicense : scheduleLicense);
                        service.reload();
                    }
                    return null;
                });
                List<Future<?>> readers = new java.util.ArrayList<>();
                for (int i = 0; i < 4; i++) {
                    readers.add(executor.submit(() -> {
                        start.await();
                        for (int j = 0; j < 3000; j++) {
                            LicenseStatus status = service.status();
                            Set<String> features = Set.copyOf(status.getFeatures());
                            boolean schedule = features.equals(Set.of("schedule"))
                                    && status.getMaxUsers() == 8;
                            boolean embed = features.equals(Set.of("embed"))
                                    && status.getMaxUsers() == 12;
                            assertThat(status.isValid()).isTrue();
                            assertThat(schedule || embed)
                                    .as("功能与容量应来自同一次重载的许可证快照")
                                    .isTrue();
                        }
                        return null;
                    }));
                }
                start.countDown();
                reloader.get();
                for (Future<?> reader : readers) {
                    reader.get();
                }
            } finally {
                executor.shutdownNow();
            }
        }

        @Test
        @DisplayName("已过期的授权不可用，并给出到期提示")
        void shouldRejectExpiredLicense() throws Exception {
            KeyPair pair = newKeyPair();
            String token = issue(pair.getPrivate(), payload(Map.of(
                    "expiresAt", LocalDate.now().minusDays(1).toString())));

            LicenseService service = service(licensedProperties(pair.getPublic(), token));

            assertThat(service.isValid()).isFalse();
            assertThat(service.status().getMessage()).contains("到期");
        }

        @Test
        @DisplayName("服务跨过到期日后无需重载即可关闭功能")
        void shouldExpireWhileServiceIsRunning() throws Exception {
            LocalDate today = LocalDate.now();
            MutableClock clock = new MutableClock(today.atStartOfDay(ZoneOffset.UTC).toInstant(), ZoneOffset.UTC);
            KeyPair pair = newKeyPair();
            String token = issue(pair.getPrivate(), payload(Map.of(
                    "notBefore", today.toString(),
                    "expiresAt", today.toString(),
                    "features", List.of("schedule"))));
            LicenseService service = serviceWithClock(licensedProperties(pair.getPublic(), token), clock);

            assertThat(service.isValid()).isTrue();
            assertThat(service.hasFeature(LicenseFeature.SCHEDULE)).isTrue();

            clock.set(today.plusDays(1));

            assertThat(service.isValid()).isFalse();
            assertThat(service.hasFeature(LicenseFeature.SCHEDULE)).isFalse();
            assertThat(service.status().isValid()).isFalse();
            assertThat(service.status().getMessage()).contains("到期");
        }

        @Test
        @DisplayName("到期日当天仍可使用功能")
        void shouldRemainValidOnExpiryDate() throws Exception {
            LocalDate today = LocalDate.now();
            MutableClock clock = new MutableClock(today.atStartOfDay(ZoneOffset.UTC).toInstant(), ZoneOffset.UTC);
            KeyPair pair = newKeyPair();
            String token = issue(pair.getPrivate(), payload(Map.of(
                    "expiresAt", today.toString(),
                    "features", List.of("schedule"))));
            LicenseService service = serviceWithClock(licensedProperties(pair.getPublic(), token), clock);

            assertThat(service.hasFeature(LicenseFeature.SCHEDULE)).isTrue();
        }

        @Test
        @DisplayName("未生效的授权不可用")
        void shouldRejectNotYetEffectiveLicense() throws Exception {
            KeyPair pair = newKeyPair();
            String token = issue(pair.getPrivate(), payload(Map.of(
                    "notBefore", LocalDate.now().plusDays(10).toString(),
                    "expiresAt", LocalDate.now().plusDays(400).toString())));

            LicenseService service = service(licensedProperties(pair.getPublic(), token));

            assertThat(service.isValid()).isFalse();
            assertThat(service.status().getMessage()).contains("尚未生效");
        }

        @Test
        @DisplayName("非法到期日期按无效授权处理而不是永久授权")
        void shouldRejectMalformedExpiryDate() throws Exception {
            KeyPair pair = newKeyPair();
            String token = issue(pair.getPrivate(), payload(Map.of(
                    "expiresAt", "not-a-date",
                    "features", List.of("schedule"))));

            LicenseService service = service(licensedProperties(pair.getPublic(), token));

            assertThat(service.isValid()).isFalse();
            assertThat(service.hasFeature(LicenseFeature.SCHEDULE)).isFalse();
            assertThat(service.status().getMessage()).contains("日期");
        }

        @Test
        @DisplayName("机器绑定不匹配时拒绝授权")
        void shouldRejectWrongMachineBinding() throws Exception {
            KeyPair pair = newKeyPair();
            String token = issue(pair.getPrivate(), payload(Map.of(
                    "expiresAt", LocalDate.now().plusDays(100).toString(),
                    "machineBinding", "sha256:00000000000000000000000000000000")));

            LicenseService service = service(licensedProperties(pair.getPublic(), token));

            assertThat(service.isValid()).isFalse();
            assertThat(service.status().getMessage()).contains("与本机不匹配");
        }

        @Test
        @DisplayName("未填写到期日的授权视为永久有效")
        void shouldAcceptPerpetualLicense() throws Exception {
            KeyPair pair = newKeyPair();
            String token = issue(pair.getPrivate(), payload(Map.of("licensee", "买断客户")));

            LicenseService service = service(licensedProperties(pair.getPublic(), token));

            assertThat(service.isValid()).isTrue();
            assertThat(service.status().getDaysRemaining()).isNull();
            assertThat(service.status().getMessage()).contains("永久");
        }

        @Test
        @DisplayName("无法识别的功能 key 被忽略，不影响其余功能生效")
        void shouldIgnoreUnknownFeatureKeys() throws Exception {
            KeyPair pair = newKeyPair();
            String token = issue(pair.getPrivate(), payload(Map.of(
                    "expiresAt", LocalDate.now().plusDays(10).toString(),
                    "features", List.of("schedule", "future_feature_xyz"))));

            LicenseService service = service(licensedProperties(pair.getPublic(), token));

            assertThat(service.isValid()).isTrue();
            assertThat(service.hasFeature(LicenseFeature.SCHEDULE)).isTrue();
            assertThat(service.status().getFeatures()).containsExactly("schedule");
        }
    }

    @Nested
    @DisplayName("机器指纹")
    class Fingerprint {

        @Test
        @DisplayName("同一台机器多次计算结果一致")
        void shouldBeStable() {
            String first = MachineFingerprint.compute();
            String second = MachineFingerprint.compute();
            assertThat(first).isEqualTo(second);
        }

        @Test
        @DisplayName("未绑定指纹时一律放行")
        void shouldPassWhenNotBound() {
            assertThat(MachineFingerprint.matches(null, "sha256:abc")).isTrue();
            assertThat(MachineFingerprint.matches("", "sha256:abc")).isTrue();
        }

        @Test
        @DisplayName("要求绑定但采集不到指纹时拒绝，避免放开限制")
        void shouldRejectWhenBindingRequiredButUnavailable() {
            assertThat(MachineFingerprint.matches("sha256:abc", null)).isFalse();
        }
    }

    // ------------------------------------------------------------------
    // 测试辅助
    // ------------------------------------------------------------------

    private static final class MutableClock extends Clock {
        private final AtomicReference<Instant> instant;
        private final ZoneId zone;

        private MutableClock(Instant instant, ZoneId zone) {
            this.instant = new AtomicReference<>(instant);
            this.zone = zone;
        }

        private void set(LocalDate date) {
            instant.set(date.atStartOfDay(zone).toInstant());
        }

        @Override
        public ZoneId getZone() {
            return zone;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return new MutableClock(instant(), zone);
        }

        @Override
        public Instant instant() {
            return instant.get();
        }
    }

    private static void writeLicenseAtomically(Path file, String token) throws Exception {
        Path temp = Files.createTempFile(file.getParent(), "license-reload", ".key");
        try {
            Files.writeString(temp, token, StandardCharsets.UTF_8);
            Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private static KeyPair newKeyPair() {
        try {
            return KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static Map<String, Object> payload(Map<String, Object> overrides) {
        Map<String, Object> base = new java.util.LinkedHashMap<>();
        base.put("v", 1);
        base.put("licenseId", "CR-TEST-0001");
        base.put("licensee", "测试公司");
        base.put("edition", "ENTERPRISE");
        base.put("features", List.of("schedule", "embed"));
        base.put("maxDatasources", -1);
        base.put("maxUsers", -1);
        base.put("issuedAt", LocalDate.now().toString());
        base.put("notBefore", LocalDate.now().toString());
        base.put("expiresAt", "");
        base.put("machineBinding", "");
        base.putAll(overrides);
        return base;
    }

    private static String issue(PrivateKey privateKey, Map<String, Object> payload) throws Exception {
        byte[] bytes = MAPPER.writeValueAsBytes(payload);
        Signature signer = Signature.getInstance("Ed25519");
        signer.initSign(privateKey);
        signer.update(bytes);
        Base64.Encoder encoder = Base64.getUrlEncoder().withoutPadding();
        return "CRPT1." + encoder.encodeToString(bytes) + "." + encoder.encodeToString(signer.sign());
    }

    private static LicenseProperties licensedProperties(PublicKey publicKey, String token) throws Exception {
        Path file = Files.createTempFile("license-test", ".key");
        Files.writeString(file, token, StandardCharsets.UTF_8);
        file.toFile().deleteOnExit();

        LicenseProperties props = new LicenseProperties();
        props.setEnforce(true);
        props.setFile(file.toAbsolutePath().toString());
        props.setPublicKey(Base64.getEncoder().encodeToString(publicKey.getEncoded()));
        return props;
    }

    private static LicenseService serviceWithClock(LicenseProperties props, Clock clock) {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("prod");
        LicenseService service = new LicenseService(
                props, new DefaultResourceLoader(), new RuntimeEnvironment(environment), clock);
        service.init();
        return service;
    }

    private static LicenseService service(LicenseProperties props) {
        return service(props, new MockEnvironment(), null);
    }

    private static LicenseService service(LicenseProperties props, String profile, String remoteAddress) {
        return service(props, profile, remoteAddress, null);
    }

    private static LicenseService service(LicenseProperties props, String profile, String remoteAddress,
                                          String forwardedFor) {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles(profile);
        LicenseService service = service(props, environment, remoteAddress, forwardedFor);
        return service;
    }

    private static LicenseService service(LicenseProperties props, MockEnvironment environment,
                                          String remoteAddress) {
        return service(props, environment, remoteAddress, null);
    }

    private static LicenseService service(LicenseProperties props, MockEnvironment environment,
                                          String remoteAddress, String forwardedFor) {
        LicenseService service = new LicenseService(
                props, new DefaultResourceLoader(), new RuntimeEnvironment(environment), Clock.systemDefaultZone());
        service.init();
        if (remoteAddress != null) {
            MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/reports");
            request.setRemoteAddr(remoteAddress);
            if (forwardedFor != null) {
                request.addHeader("X-Forwarded-For", forwardedFor);
            }
            RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        } else {
            RequestContextHolder.resetRequestAttributes();
        }
        return service;
    }
}
