/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.infra.exec;

import java.util.List;

/**
 * 流式查询的逐行回调。配合 SqlExecutor.streamExecute 使用,
 * 避免 10 万+ 行结果全量加载进内存。
 */
@FunctionalInterface
public interface RowConsumer {
    /**
     * @param columns  列元数据 (首行前调用一次, batch=null)
     * @param batch    本批数据 (每批 fetchSize 行); columns!=null 且 batch=null 表示仅传列头
     * @param rowNum   已处理的行数 (含本批)
     */
    void accept(List<ColumnMeta> columns, List<List<Object>> batch, int rowNum) throws Exception;
}