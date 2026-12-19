/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.exporttask.handler;

import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;

import java.sql.CallableStatement;
import java.sql.Clob;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/**
 * JSONB/CLOB 类型处理器（2026-08-22 Oracle 兼容改造）。
 *
 * 背景：元库 jsonb 字段（PG）在 Oracle 侧为 CLOB 列。原实现
 *  - 写入：ps.setObject(..., Types.OTHER) —— Oracle 报 ORA-17004（历史踩坑）
 *  - 读取：result.toString() —— oracle.sql.CLOB 输出对象引用（oracle.sql.CLOB@xxx）
 *
 * 改造：按连接数据库类型自适应
 *  - Oracle：写入 setString（CLOB 列接受）；读取 Clob.getSubString
 *  - PostgreSQL：保持 setObject(..., Types.OTHER)（jsonb 需要）与 toString 语义
 */
public class PostgresJsonbTypeHandler extends BaseTypeHandler<String> {

    private static volatile Boolean oracleDatabase;

    @Override
    public void setNonNullParameter(PreparedStatement ps, int i, String parameter, JdbcType jdbcType) throws SQLException {
        if (isOracle(ps)) {
            ps.setString(i, parameter);
        } else {
            // PostgreSQL jsonb：Types.OTHER 触发驱动 JSON 绑定
            ps.setObject(i, parameter, java.sql.Types.OTHER);
        }
    }

    @Override
    public String getNullableResult(ResultSet rs, String columnName) throws SQLException {
        return readClobSafe(rs.getObject(columnName));
    }

    @Override
    public String getNullableResult(ResultSet rs, int columnIndex) throws SQLException {
        return readClobSafe(rs.getObject(columnIndex));
    }

    @Override
    public String getNullableResult(CallableStatement cs, int columnIndex) throws SQLException {
        return readClobSafe(cs.getObject(columnIndex));
    }

    private String readClobSafe(Object result) throws SQLException {
        if (result == null) {
            return null;
        }
        if (result instanceof Clob clob) {
            long len = clob.length();
            return len == 0 ? "" : clob.getSubString(1, (int) Math.min(len, Integer.MAX_VALUE));
        }
        return String.valueOf(result);
    }

    private boolean isOracle(PreparedStatement ps) {
        if (oracleDatabase == null) {
            synchronized (PostgresJsonbTypeHandler.class) {
                if (oracleDatabase == null) {
                    boolean oracle = false;
                    try {
                        String product = ps.getConnection().getMetaData().getDatabaseProductName();
                        oracle = product != null && product.toLowerCase().contains("oracle");
                    } catch (Exception ignored) {
                    }
                    oracleDatabase = oracle;
                }
            }
        }
        return oracleDatabase;
    }
}