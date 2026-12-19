/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.dynamicdict.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.customreport.module.exporttask.handler.PostgresJsonbTypeHandler;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName(value = "dynamic_dict", autoResultMap = true)
public class DynamicDict {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String code;
    private String name;
    private String sourceType;        // sql / manual
    private Long datasourceId;
    private String sqlTemplate;
    @TableField(typeHandler = PostgresJsonbTypeHandler.class)
    private String manualOptions;     // JSON: [{"value":"x","label":"y"}]
    private Integer cacheSeconds;
    private Boolean remoteSearch;
    private String keywordParam;
    private Boolean treeMode;
    private String treeIdCol;
    private String treeParentCol;
    private String treeLabelCol;
    private String treeRootValue;
    private Integer lazyThreshold;
    private Boolean cascaderMode;     // M8 增强: true=el-cascader 级联渲染
    private String apiUrl;            // sourceType=api 时的 URL 模板, 支持 ${xxx} 变量
    private String labelApiUrl;       // API 模式标签查询 URL, 传 value 参数, 返回 {value,label,fullPath}; 为空时回退到递归遍历
    private Integer status;
    private String remark;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}