/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.config;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.TenantLineInnerInterceptor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

import java.util.Optional;

/**
 * MyBatis-Plus 配置（2026-08-22 迁移兼容）：
 * 分页插件方言按主数据源 URL 自适应（PostgreSQL → POSTGRE_SQL，Oracle → ORACLE），
 * 支持 dev(PG) 与 oracle profile 双环境切换。
 */
@Configuration
public class MybatisPlusConfig {

    private final Environment environment;

    public MybatisPlusConfig(Environment environment) {
        this.environment = environment;
    }

    @Bean
    public MybatisPlusInterceptor mybatisPlusInterceptor(
            Optional<TenantDynamicTablePolicy> dynamicTablePolicy) {
        MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();
        String url = environment.getProperty("spring.datasource.url", "").toLowerCase();
        DbType dbType;
        if (url.contains("oracle")) {
            dbType = DbType.ORACLE;
        } else if (url.contains("postgresql")) {
            dbType = DbType.POSTGRE_SQL;
        } else {
            dbType = DbType.OTHER; // 自动探测
        }
        // TenantLine must run before pagination so every count/page query gets the same predicate.
        interceptor.addInnerInterceptor(new TenantLineInnerInterceptor(
            new TenantLineHandlerImpl(dynamicTablePolicy)));
        interceptor.addInnerInterceptor(new PaginationInnerInterceptor(dbType));
        return interceptor;
    }
}
