/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
@EnableAsync
@EnableScheduling
@MapperScan({"com.customreport.module.**.mapper", "com.customreport.common.tenant.mapper"})
public class CustomReportApplication {
    public static void main(String[] args) {
        SpringApplication.run(CustomReportApplication.class, args);
    }
}

