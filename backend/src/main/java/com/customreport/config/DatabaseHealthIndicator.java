/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.config;

import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.stereotype.Component;
import lombok.extern.slf4j.Slf4j;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * 自定义健康检查：数据库连接 + 响应时间。
 * <p>
 * 访问: GET /actuator/health
 * <p>响应详情不包含 JDBC URL、数据库版本或底层异常文本，避免诊断配置误开时泄露
 * 部署信息和连接凭据。</p>
 */
@Slf4j
@Component("dbHealth")
public class DatabaseHealthIndicator implements HealthIndicator {

    private final DataSource dataSource;

    public DatabaseHealthIndicator(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    private String healthCheckSql(Connection conn) {
        try {
            String product = conn.getMetaData().getDatabaseProductName();
            if (product != null && product.toLowerCase(Locale.ROOT).contains("oracle")) {
                return "SELECT 1 FROM DUAL";
            }
        } catch (Exception e) {
            log.debug("读取数据库产品名失败，按通用健康检查 SQL 执行: {}", e.getClass().getSimpleName());
        }
        return "SELECT 1";
    }

    @Override
    public Health health() {
        try (Connection conn = dataSource.getConnection();
             Statement stmt = conn.createStatement()) {
            long start = System.currentTimeMillis();
            // Oracle 11g 不支持无 FROM 的 SELECT 1；其余数据库保持原查询。
            try (ResultSet rs = stmt.executeQuery(healthCheckSql(conn))) {
                rs.next();
            }
            long latency = System.currentTimeMillis() - start;

            Map<String, Object> details = new LinkedHashMap<>();
            details.put("latencyMs", latency);

            return Health.up()
                    .withDetails(details)
                    .build();
        } catch (Exception e) {
            log.warn("数据库健康检查失败: {}", e.getClass().getSimpleName());
            return Health.down()
                    .withDetail("reason", "database connectivity check failed")
                    .build();
        }
    }
}
