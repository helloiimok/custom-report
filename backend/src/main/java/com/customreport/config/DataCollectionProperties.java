/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 采集中心部署级配置。
 *
 * <p>采集数据资产在发布时要把物理表包成受控 Dataset，需要知道「历史表所在的主库」
 * 对应哪个数据源。历史上这一步靠连接串是否包含 {@code /custom_report} 推断，库名一改
 * 或主库是 Oracle 就会失效。{@code main-datasource-id} 让部署方显式声明，优先级高于
 * 自动比对，便于把报表读流量指向只读副本。</p>
 *
 * <p>该值可空：不配置时退回自动识别，存量部署无需改动即可升级。</p>
 */
@Data
@Component
@ConfigurationProperties(prefix = "app.data-collection")
public class DataCollectionProperties {

    /** 采集历史表所在主库的数据源 ID；为空表示未显式指定。 */
    private Long mainDatasourceId;
}
