/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.config;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.springframework.beans.BeansException;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.beans.factory.support.BeanDefinitionRegistry;
import org.springframework.core.env.Environment;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.stereotype.Component;

/**
 * 社区渠道下移除增强模块的 Bean 定义，覆盖组件扫描、Mapper 扫描、配置导入与定时器。
 *
 * <p>完整渠道不执行任何裁剪。增强 Bean 被社区代码依赖时启动会直接失败，用于暴露
 * 尚未消除的跨边界依赖，而不是静默降级。
 *
 * <p>本类在 BeanFactoryPostProcessor 阶段运行，早于自动注入后处理器，因此只保留
 * 无参构造，策略对象在方法内按需构造。
 */
@Component
public class CommunityChannelBeanExcluder implements BeanFactoryPostProcessor {

    private final CommunityChannelPolicy policyOverride;

    public CommunityChannelBeanExcluder() {
        this.policyOverride = null;
    }

    CommunityChannelBeanExcluder(CommunityChannelPolicy policy) {
        this.policyOverride = policy;
    }

    @Override
    public void postProcessBeanFactory(ConfigurableListableBeanFactory beanFactory) throws BeansException {
        CommunityChannelPolicy policy = policyOverride != null
                ? policyOverride
                : new CommunityChannelPolicy(new DefaultResourceLoader(), beanFactory.getBean(Environment.class));
        if (!policy.isCommunity()) {
            return;
        }
        if (!(beanFactory instanceof BeanDefinitionRegistry registry)) {
            return;
        }

        Set<String> extendedFactories = new HashSet<>();
        for (String name : registry.getBeanDefinitionNames()) {
            if (policy.isExtendedClass(registry.getBeanDefinition(name).getBeanClassName())) {
                extendedFactories.add(name);
            }
        }

        List<String> removals = new ArrayList<>();
        for (String name : registry.getBeanDefinitionNames()) {
            if (isExtended(policy, registry.getBeanDefinition(name), extendedFactories)) {
                removals.add(name);
            }
        }
        for (String name : removals) {
            if (registry.containsBeanDefinition(name)) {
                registry.removeBeanDefinition(name);
            }
        }
    }

    private boolean isExtended(CommunityChannelPolicy policy, BeanDefinition definition, Set<String> extendedFactories) {
        if (policy.isExtendedClass(definition.getBeanClassName())) {
            return true;
        }
        String factoryBean = definition.getFactoryBeanName();
        if (factoryBean != null && extendedFactories.contains(factoryBean)) {
            return true;
        }
        Object mapperInterface = definition.getPropertyValues().get("mapperInterface");
        if (mapperInterface instanceof String value) {
            return policy.isExtendedClass(value);
        }
        if (mapperInterface instanceof Class<?> value) {
            return policy.isExtendedClass(value.getName());
        }
        return false;
    }
}
