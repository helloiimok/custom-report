/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.license;

import com.customreport.config.RuntimeEnvironment;
import com.customreport.infra.web.ClientIpResolver;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.nio.charset.StandardCharsets;
import java.security.PublicKey;
import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * 授权服务：加载 license.key、验签、判定档位与功能开关。
 * <p>
 * 设计要点：
 * <ul>
 *   <li>完全离线校验，适配政务内网；</li>
 *   <li>只存公钥，拿到源码也伪造不了授权；</li>
 *   <li>校验失败一律降级为社区版，不因为授权问题让服务起不来。</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LicenseService {

    private final LicenseProperties properties;
    private final ResourceLoader resourceLoader;
    private final RuntimeEnvironment runtimeEnvironment;
    private final Clock clock;

    /** 一次原子替换的授权状态，避免功能、配额和说明来自不同次重载。 */
    private volatile LicenseState state = new LicenseState(null, null, Collections.emptySet(), "未加载授权文件");

    private volatile String machineFingerprint;

    @PostConstruct
    public void init() {
        this.machineFingerprint = MachineFingerprint.compute();
        reload();
    }

    /** 重新加载授权文件。修改 license.key 后无需重启即可生效。 */
    public synchronized void reload() {
        LicenseState previous = state;
        if (!StringUtils.hasText(properties.getPublicKey()) && !StringUtils.hasText(properties.getPublicKeyFile())) {
            String message = "未配置验签公钥（license.public-key），当前为社区版";
            failReload(previous, message);
            log.info("【授权】{}，商业功能{}", message, properties.isEnforce()
                    ? "不可用"
                    : "仅在显式 dev/test profile 且本机访问时放开");
            return;
        }

        PublicKey publicKey;
        try {
            publicKey = resolvePublicKey();
        } catch (RuntimeException e) {
            String message = "公钥配置有误：" + e.getMessage();
            failReload(previous, message);
            log.warn("【授权】{}", message);
            return;
        }

        String token = readLicenseFile();
        if (token == null) {
            String message = "未找到授权文件（" + properties.getFile() + "），当前为社区版";
            failReload(previous, message);
            log.info("【授权】{}", message);
            return;
        }

        LicensePayload parsed;
        try {
            parsed = LicenseVerifier.verify(token, publicKey);
        } catch (LicenseException e) {
            String message = "授权文件无效：" + e.getMessage();
            failReload(previous, message);
            log.warn("【授权】{}", message);
            return;
        }

        String problem = validate(parsed);
        if (problem != null) {
            String message = "授权不可用：" + problem;
            failReload(previous, message);
            log.warn("【授权】{}", message);
            return;
        }

        Set<LicenseFeature> grantedFeatures = parseFeatures(parsed);
        String message;
        String currentProblem = temporalProblem(parsed);
        Integer days = daysRemaining(parsed);
        if (currentProblem != null) {
            message = currentProblem;
            log.warn("【授权】{}", message);
        } else if (days == null) {
            message = "授权有效（永久）";
        } else if (days <= 30) {
            message = "授权有效，将于 " + parsed.getExpiresAt() + " 到期，剩余 " + days + " 天";
            log.warn("【授权】即将到期：{}，剩余 {} 天，请联系 helloimok@foxmail.com 续期",
                    parsed.getExpiresAt(), days);
        } else {
            message = "授权有效，有效期至 " + parsed.getExpiresAt();
        }

        state = new LicenseState(parsed, parsed, grantedFeatures, message);
        log.info("【授权】{} | 被许可方：{} | 档位：{} | 功能：{}",
                message,
                parsed.getLicensee(),
                LicenseEdition.parse(parsed.getEdition()).getLabel(),
                isValid(state) && !grantedFeatures.isEmpty() ? grantedFeatures : "（无）");
    }

    private void failReload(LicenseState previous, String message) {
        state = new LicenseState(null, previous.quotaPayload(), Collections.emptySet(), message);
    }

    // ------------------------------------------------------------------
    // 对外能力
    // ------------------------------------------------------------------

    /** 是否持有有效授权 */
    public boolean isValid() {
        return isValid(state);
    }

    private boolean isValid(LicenseState current) {
        return current.candidate() != null && temporalProblem(current.candidate()) == null;
    }

    public LicenseEdition getEdition() {
        LicenseState current = state;
        return !isValid(current) ? LicenseEdition.COMMUNITY
                : LicenseEdition.parse(current.candidate().getEdition());
    }

    /** 当前有效许可证，仅供需要企业功能权益的调用方读取。 */
    public LicensePayload getPayload() {
        LicenseState current = state;
        return isValid(current) ? copyPayload(current.candidate()) : null;
    }

    /** 最近一次验签、字段和机器绑定均可信的容量载荷；失效或重载失败不解除有限配额。 */
    public LicensePayload getQuotaPayload() {
        return copyPayload(state.quotaPayload());
    }

    private static LicensePayload copyPayload(LicensePayload source) {
        if (source == null) return null;
        LicensePayload copy = new LicensePayload();
        copy.setV(source.getV());
        copy.setLicenseId(source.getLicenseId());
        copy.setLicensee(source.getLicensee());
        copy.setEdition(source.getEdition());
        copy.setFeatures(source.getFeatures() == null ? null : List.copyOf(source.getFeatures()));
        copy.setMaxDatasources(source.getMaxDatasources());
        copy.setMaxUsers(source.getMaxUsers());
        copy.setIssuedAt(source.getIssuedAt());
        copy.setNotBefore(source.getNotBefore());
        copy.setExpiresAt(source.getExpiresAt());
        copy.setMachineBinding(source.getMachineBinding());
        return copy;
    }

    /**
     * 是否允许使用某商业功能。
     * <p>
     * 只有显式激活 dev/test profile 且请求来自本机时，开发豁免才会放开全部功能；
     * 其他场景均按授权文件中的功能集合判定。
     */
    public boolean hasFeature(LicenseFeature feature) {
        if (isDevelopmentExemptionActive()) {
            return true;
        }
        LicenseState current = state;
        return isValid(current) && current.features().contains(feature);
    }

    /**
     * 断言功能可用，否则抛出 403，交由前端提示"需要商业授权"。
     */
    public void requireFeature(LicenseFeature feature) {
        requireFeatures(feature);
    }

    /**
     * 断言调用所需的全部功能均已授权。组合判断固定使用同一授权状态快照，
     * 避免文件重载恰好发生在多个 key 检查之间时产生混合结果。
     */
    public void requireFeatures(LicenseFeature... features) {
        if (features == null || features.length == 0 || isDevelopmentExemptionActive()) {
            return;
        }
        LicenseState current = state;
        boolean valid = isValid(current);
        for (LicenseFeature feature : features) {
            if (feature == null) {
                throw new IllegalArgumentException("License feature must not be null");
            }
            if (valid && current.features().contains(feature)) {
                continue;
            }
            throw LicenseDenial.exception(feature, buildLockedMessage(feature));
        }
    }

    /** 构造给终端用户看的中文提示，避免暴露成"服务器错误"。 */
    public String buildLockedMessage(LicenseFeature feature) {
        String head = "「" + feature.getLabel() + "」属于商业版功能，当前版本未开通。";
        LicenseState current = state;
        LicensePayload candidate = current.candidate();
        if (candidate == null) {
            if (!properties.isEnforce() && runtimeEnvironment.isExplicitDevelopmentProfile()
                    && !isLoopbackRequest()) {
                return head + "当前开发授权豁免仅允许本机访问，请从服务器本机打开或配置商业授权。";
            }
            return head + current.loadMessage() + "。如需使用，请联系授权签发方获取或恢复授权。";
        }
        String problem = temporalProblem(candidate);
        if (problem != null) {
            return head + problem + "。请联系授权签发方处理。";
        }
        return head + "当前授权为" + LicenseEdition.parse(candidate.getEdition()).getLabel()
                + "，如需开通请调整授权范围后重新签发授权文件。";
    }

    /** 组装状态，供接口与前端使用。 */
    public LicenseStatus status() {
        LicenseState current = state;
        LicensePayload candidate = current.candidate();
        LicenseStatus status = new LicenseStatus();
        status.setMachineFingerprint(machineFingerprint);
        boolean valid = isValid(current);
        LicenseEdition edition = valid ? LicenseEdition.parse(candidate.getEdition()) : LicenseEdition.COMMUNITY;
        status.setCommunity(!valid);
        status.setValid(valid);
        status.setEdition(edition.name());
        status.setEditionLabel(edition.getLabel());

        LicensePayload quotaPayload = current.quotaPayload();
        status.setMaxDatasources(quotaPayload == null || quotaPayload.getMaxDatasources() == null
                ? -1 : quotaPayload.getMaxDatasources());
        status.setMaxUsers(quotaPayload == null || quotaPayload.getMaxUsers() == null
                ? -1 : quotaPayload.getMaxUsers());

        if (candidate == null) {
            if (isDevelopmentExemptionActive()) {
                status.setMessage(current.loadMessage() + "（当前开发环境仅对本机访问放开商业功能）");
            } else if (!properties.isEnforce() && runtimeEnvironment.isExplicitDevelopmentProfile()) {
                status.setMessage(current.loadMessage()
                        + "（开发授权豁免已启用，但当前请求不是本机访问，商业功能保持锁定）");
            } else {
                status.setMessage(current.loadMessage());
            }
            status.setFeatures(List.of());
            return status;
        }

        status.setLicensee(candidate.getLicensee());
        status.setLicenseId(candidate.getLicenseId());
        status.setExpiresAt(candidate.getExpiresAt());
        status.setDaysRemaining(daysRemaining(candidate));

        List<String> keys = new ArrayList<>();
        if (valid) {
            for (LicenseFeature feature : current.features()) {
                keys.add(feature.getKey());
            }
        }
        Collections.sort(keys);
        status.setFeatures(keys);
        status.setMessage(valid ? current.loadMessage() : temporalProblem(candidate));
        return status;
    }

    // ------------------------------------------------------------------
    // 内部实现
    // ------------------------------------------------------------------

    /** 校验授权日期格式与机器绑定；日期有效期在每次准入时动态判定。 */
    private String validate(LicensePayload parsed) {
        if (StringUtils.hasText(parsed.getNotBefore()) && parseDate(parsed.getNotBefore()) == null) {
            return "授权生效日期格式错误";
        }
        if (StringUtils.hasText(parsed.getExpiresAt()) && parseDate(parsed.getExpiresAt()) == null) {
            return "授权到期日期格式错误";
        }
        if (!MachineFingerprint.matches(parsed.getMachineBinding(), machineFingerprint)) {
            return "授权与本机不匹配。本机指纹 " + machineFingerprint
                    + "，授权绑定 " + parsed.getMachineBinding();
        }
        return null;
    }

    private String temporalProblem(LicensePayload parsed) {
        LocalDate today = LocalDate.now(clock);
        LocalDate notBefore = parseDate(parsed.getNotBefore());
        if (notBefore != null && today.isBefore(notBefore)) {
            return "授权尚未生效（生效日 " + parsed.getNotBefore() + "）";
        }
        LocalDate expiresAt = parseDate(parsed.getExpiresAt());
        if (expiresAt != null && today.isAfter(expiresAt)) {
            return "授权已于 " + parsed.getExpiresAt() + " 到期";
        }
        return null;
    }

    private Set<LicenseFeature> parseFeatures(LicensePayload parsed) {
        if (parsed.getFeatures() == null || parsed.getFeatures().isEmpty()) {
            return Collections.emptySet();
        }
        Set<LicenseFeature> result = EnumSet.noneOf(LicenseFeature.class);
        for (String key : parsed.getFeatures()) {
            LicenseFeature feature = LicenseFeature.fromKey(key);
            if (feature == null) {
                log.warn("【授权】忽略无法识别的功能 key：{}（可能是更高版本签发的授权）", key);
                continue;
            }
            result.add(feature);
        }
        return Collections.unmodifiableSet(result);
    }

    private Integer daysRemaining(LicensePayload parsed) {
        LocalDate expiresAt = parseDate(parsed.getExpiresAt());
        if (expiresAt == null) {
            return null;
        }
        return (int) ChronoUnit.DAYS.between(LocalDate.now(clock), expiresAt);
    }

    private static LocalDate parseDate(String value) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        try {
            return LocalDate.parse(value.trim());
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 未显式配置 profile 时 Spring 使用 application.yml 中的安全默认 profile。
     * 只有显式激活 dev/test 且请求确实来自本机时，开发豁免才会生效。
     */
    public boolean isDevelopmentExemptionActive() {
        if (properties.isEnforce()) {
            return false;
        }
        return runtimeEnvironment.isExplicitDevelopmentProfile() && isLoopbackRequest();
    }

    private boolean isLoopbackRequest() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            String remoteAddress = new ClientIpResolver(properties.getDevLoopbackAddresses())
                    .resolve(attributes.getRequest());
            if (StringUtils.hasText(remoteAddress)) {
                return ClientIpResolver.ipInWhitelist(remoteAddress, properties.getDevLoopbackAddresses());
            }
        }
        return false;
    }

    private PublicKey resolvePublicKey() {
        String inline = properties.getPublicKey();
        if (StringUtils.hasText(inline)) {
            return LicenseVerifier.parsePublicKey(inline);
        }
        String fromFile = readResource(properties.getPublicKeyFile());
        if (fromFile == null) {
            throw new LicenseException("公钥文件不存在：" + properties.getPublicKeyFile());
        }
        return LicenseVerifier.parsePublicKey(fromFile);
    }

    private String readLicenseFile() {
        return readResource(properties.getFile());
    }

    /**
     * 读取授权/公钥文件，支持三种写法，失败返回 null：
     * <ul>
     *   <li>{@code classpath:license.key} —— 打进 jar 或放在 resources 下；</li>
     *   <li>{@code file:/etc/customreport/license.key} —— 显式文件路径；</li>
     *   <li>{@code /etc/customreport/license.key} —— 绝对路径，自动补 file: 前缀。</li>
     * </ul>
     * 注意：不能把绝对路径直接交给 ResourceLoader —— 以 "/" 开头时它会被当成
     * classpath 路径处理，导致部署时明明有文件却读不到。
     */
    private String readResource(String location) {
        if (!StringUtils.hasText(location)) {
            return null;
        }
        String resolved = normalizeLocation(location.trim());
        try {
            Resource resource = resourceLoader.getResource(resolved);
            if (!resource.exists()) {
                return null;
            }
            try (var in = resource.getInputStream()) {
                return new String(in.readAllBytes(), StandardCharsets.UTF_8).trim();
            }
        } catch (Exception e) {
            log.warn("【授权】读取 {} 失败：{}", resolved, e.getMessage());
            return null;
        }
    }

    /** 把裸的绝对路径补成 file: 前缀；已带前缀或相对路径保持原样（按 classpath 处理）。 */
    private static String normalizeLocation(String location) {
        if (location.startsWith("classpath:") || location.startsWith("file:")
                || location.startsWith("http:") || location.startsWith("https:")) {
            return location;
        }
        boolean absolute = location.startsWith("/") || location.matches("^[A-Za-z]:[\\\\/].*");
        return absolute ? "file:" + location : location;
    }

    private record LicenseState(LicensePayload candidate, LicensePayload quotaPayload,
                                Set<LicenseFeature> features, String loadMessage) {
        private LicenseState {
            features = features == null ? Collections.emptySet() : Set.copyOf(features);
            loadMessage = loadMessage == null ? "" : loadMessage;
        }
    }
}
