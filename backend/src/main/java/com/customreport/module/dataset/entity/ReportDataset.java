/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.dataset.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("report_dataset")
public class ReportDataset {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String name;
    private String code;
    private Long datasourceId;
    private String sqlTemplate;
    private String description;
    private Long ownerId;
    private Integer status;
    private Integer versionNo;
    /** 受控数据源类型：DATA_COLLECTION_ASSET 表示采集资产映射。 */
    private String sourceType;
    /** 受控数据源业务键，例如采集资产编码。 */
    private String sourceKey;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
