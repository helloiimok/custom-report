/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.infra.dialect;

import lombok.extern.slf4j.Slf4j;
import org.apache.ibatis.binding.MapperMethod;
import org.apache.ibatis.cache.CacheKey;
import org.apache.ibatis.executor.Executor;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.mapping.ParameterMapping;
import org.apache.ibatis.plugin.Interceptor;
import org.apache.ibatis.plugin.Intercepts;
import org.apache.ibatis.plugin.Invocation;
import org.apache.ibatis.plugin.Plugin;
import org.apache.ibatis.plugin.Signature;
import org.apache.ibatis.session.ResultHandler;
import org.apache.ibatis.session.RowBounds;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * MyBatis SQL 方言改写拦截器（Oracle 11g 兼容，2026-08-22 迁移实施）。
 *
 * 背景：元库 Mapper 注解 SQL 混用 PG 语法（`LIMIT n`），Oracle 11g 无法执行（ORA-00933）。
 * 功能：当 app.db-dialect=oracle 时，将 SELECT 语句结尾的 `LIMIT n [OFFSET m]`
 *       （字面量或绑定参数）改写为 Oracle 11g 的 ROWNUM 两层分页；
 *       兼容 `LIMIT n FOR UPDATE SKIP LOCKED`（FOR UPDATE 保留在外层）。
 * PostgreSQL 下不改写（原 SQL 原生可用）。
 *
 * 触发条件：--spring 配置 app.db-dialect=oracle（或启动参数 --app.db-dialect=oracle）
 */
@Slf4j
@Component
@Intercepts({
    @Signature(type = Executor.class, method = "query",
        args = {MappedStatement.class, Object.class, RowBounds.class, ResultHandler.class}),
    @Signature(type = Executor.class, method = "query",
        args = {MappedStatement.class, Object.class, RowBounds.class, ResultHandler.class,
                CacheKey.class, BoundSql.class})
})
public class DbDialectSqlInterceptor implements Interceptor {

    @Value("${app.db-dialect:auto}")
    private String dbDialect;

    private final Environment environment;

    public DbDialectSqlInterceptor(Environment environment) {
        this.environment = environment;
    }

    private static final String VALUE_TOKEN =
        "(?:\\d+|\\?|\\$\\{[^}]+}|\\#\\{[^}]+})";

    /** SELECT 语句结尾 LIMIT n [OFFSET m]（含 FOR UPDATE SKIP LOCKED 后缀与绑定参数） */
    private static final Pattern LIMIT_PATTERN = Pattern.compile(
        "(?is)^(\\s*SELECT\\b[\\s\\S]*?)\\s+LIMIT\\s+(" + VALUE_TOKEN + ")" +
            "(?:\\s+OFFSET\\s+(" + VALUE_TOKEN + "))?(\\s+FOR\\s+UPDATE[\\s\\S]*)?$");

    @Override
    public Object intercept(Invocation invocation) throws Throwable {
        if (!isOracleDialect()) {
            return invocation.proceed();
        }
        Object[] args = invocation.getArgs();
        MappedStatement ms = (MappedStatement) args[0];
        Object parameter = args[1];
        BoundSql boundSql;
        if (args.length > 5 && args[5] instanceof BoundSql bs) {
            boundSql = bs;
        } else {
            boundSql = ms.getBoundSql(parameter);
        }
        String sql = boundSql.getSql();
        String rewritten = rewriteLimit(sql, parameter, boundSql);
        if (!rewritten.equals(sql)) {
            if (log.isDebugEnabled()) {
                log.debug("[DbDialect] 重写SQL: {} \n → {}", sql, rewritten);
            }
            // 通过反射替换 BoundSql.sql（仅 query 场景，不改变 parameter mappings）
            org.apache.ibatis.reflection.MetaObject meta = org.apache.ibatis.reflection.SystemMetaObject
                .forObject(boundSql);
            meta.setValue("sql", rewritten);
        }
        return invocation.proceed();
    }

    private String rewriteLimit(String sql, Object parameter, BoundSql boundSql) {
        Matcher m = LIMIT_PATTERN.matcher(sql);
        if (!m.matches()) {
            return sql;
        }
        String head = m.group(1).trim();
        String limitToken = m.group(2);
        String offsetToken = m.group(3);
        String tail = m.group(4) == null ? "" : m.group(4);
        String limitVal;
        if (limitToken.matches("\\d+")) {
            limitVal = limitToken;
        } else {
            // 绑定参数：从 BoundSql 参数映射取值
            limitVal = offsetToken == null
                ? resolveBoundValue(limitToken, parameter, boundSql, 1)
                : resolveBoundValue(limitToken, parameter, boundSql, 2);
            if (limitVal == null) {
                return sql; // 无法解析则不动
            }
        }
        long limit;
        try {
            limit = Long.parseLong(limitVal);
            if (limit < 0) return sql;
        } catch (NumberFormatException e) {
            return sql;
        }

        String offsetVal = offsetToken == null ? "0" : offsetToken;
        if (offsetToken != null && !offsetToken.matches("\\d+")) {
            offsetVal = resolveBoundValue(offsetToken, parameter, boundSql, 1);
            if (offsetVal == null) {
                return sql;
            }
        }
        long offset;
        try {
            offset = Long.parseLong(offsetVal);
            if (offset < 0) return sql;
        } catch (NumberFormatException e) {
            return sql;
        }

        if (offset == 0) {
            return "SELECT * FROM ( " + head + " ) WHERE ROWNUM <= " + limit + tail;
        }
        long upperBound;
        try {
            upperBound = Math.addExact(offset, limit);
        } catch (ArithmeticException e) {
            return sql;
        }
        return "SELECT * FROM ( SELECT _cr_page.*, ROWNUM AS _cr_row_num FROM ( "
            + head + " ) _cr_page WHERE ROWNUM <= " + upperBound
            + " ) WHERE _cr_row_num > " + offset + tail;
    }

    private String resolveBoundValue(String token, Object parameter, BoundSql boundSql,
                                     int positionFromEnd) {
        if (token.startsWith("#{") || token.startsWith("${")) {
            String name = token.substring(2, token.length() - 1).trim();
            try {
                Object v = extractParam(parameter, name);
                return v == null ? null : String.valueOf(v);
            } catch (Exception e) {
                return null;
            }
        }
        // 裸 ?（selectPending LIMIT #{limit} 会映射为 ?）
        List<ParameterMapping> mappings = boundSql.getParameterMappings();
        if (mappings.isEmpty()) {
            return null;
        }
        int index = mappings.size() - Math.max(1, positionFromEnd);
        if (index < 0 || index >= mappings.size()) {
            return null;
        }
        try {
            Object v = extractParam(parameter, mappings.get(index).getProperty());
            return v == null ? null : String.valueOf(v);
        } catch (Exception e) {
            return null;
        }
    }

    private Object extractParam(Object parameter, String name) throws Exception {
        if (parameter instanceof MapperMethod.ParamMap<?> pm) {
            return pm.get(name);
        }
        if (parameter instanceof Map<?, ?> map) {
            return map.get(name);
        }
        if (parameter != null) {
            org.apache.ibatis.reflection.MetaObject meta = org.apache.ibatis.reflection.SystemMetaObject
                .forObject(parameter);
            if (meta.hasGetter(name)) {
                return meta.getValue(name);
            }
        }
        return null;
    }

    private boolean isOracleDialect() {
        if ("oracle".equalsIgnoreCase(dbDialect)) {
            return true;
        }
        if ("auto".equalsIgnoreCase(dbDialect)) {
            String url = environment.getProperty("spring.datasource.url", "");
            return url.toLowerCase().contains("oracle");
        }
        return false;
    }

    @Override
    public Object plugin(Object target) {
        return Plugin.wrap(target, this);
    }

    @Override
    public void setProperties(Properties properties) {
    }
}
