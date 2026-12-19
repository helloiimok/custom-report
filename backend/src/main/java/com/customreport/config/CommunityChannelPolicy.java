/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.config;

import java.util.Set;

import org.springframework.core.env.Environment;
import org.springframework.core.io.ResourceLoader;

/**
 * 渠道判定：社区渠道只装配 shared + community，完整渠道装配全部模块。
 *
 * <p>社区渠道由产物内的 {@value #MARKER} 标记识别；测试或显式运行时可用
 * {@code customreport.channel=community|full} 覆盖。完整构建不打包该标记。
 *
 * <p>该类是普通对象而非 Spring Bean：它由 {@link CommunityChannelBeanExcluder}
 * 在 BeanFactoryPostProcessor 阶段自行构造，避免依赖尚未就绪的自动注入。
 */
public class CommunityChannelPolicy {

    public static final String MARKER = "META-INF/customreport/community-channel";

    /** 与 {@code release/community-release.yml} 的 {@code extended.backend_modules} 保持一致。 */
    private static final Set<String> EXTENDED_MODULES = Set.of(
            "ai", "alert", "approval", "datacollection", "embed", "exceltemplate", "geo",
            "identity", "integration", "leave", "lineage", "mask", "printtemplate", "publish",
            "reportdesigner", "schedule", "screen", "subscription", "tenant", "version");

    private final ResourceLoader resourceLoader;
    private final Environment environment;

    public CommunityChannelPolicy(ResourceLoader resourceLoader, Environment environment) {
        this.resourceLoader = resourceLoader;
        this.environment = environment;
    }

    public boolean isCommunity() {
        String channel = environment.getProperty("customreport.channel");
        if (channel != null && !channel.isBlank()) {
            return "community".equalsIgnoreCase(channel.trim());
        }
        return resourceLoader.getResource("classpath:" + MARKER).exists();
    }

    public boolean isExtendedClass(String className) {
        if (className == null) {
            return false;
        }
        for (String module : EXTENDED_MODULES) {
            if (className.startsWith("com.customreport.module." + module + ".")) {
                return true;
            }
        }
        return false;
    }

    public static Set<String> extendedModules() {
        return EXTENDED_MODULES;
    }
}
