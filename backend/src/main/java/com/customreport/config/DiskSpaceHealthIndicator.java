/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.config;

import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.stereotype.Component;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 磁盘空间健康检查。
 * <p>
 * 当可用空间 < 1GB 时报告 DOWN。
 */
@Component("diskHealth")
public class DiskSpaceHealthIndicator implements HealthIndicator {

    private static final long MIN_FREE_BYTES = 1024L * 1024 * 1024; // 1GB

    @Override
    public Health health() {
        File root = new File(System.getProperty("user.dir"));
        long total = root.getTotalSpace();
        long free = root.getFreeSpace();
        long used = total - free;
        double usagePercent = total > 0 ? (used * 100.0 / total) : 0;

        Map<String, Object> details = new LinkedHashMap<>();
        details.put("totalMB", total / (1024 * 1024));
        details.put("freeMB", free / (1024 * 1024));
        details.put("usedMB", used / (1024 * 1024));
        details.put("usagePercent", Math.round(usagePercent * 100.0) / 100.0);

        if (free < MIN_FREE_BYTES) {
            return Health.down()
                    .withDetail("reason", "Free space below 1GB threshold")
                    .withDetails(details)
                    .build();
        }

        return Health.up().withDetails(details).build();
    }
}
