/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.infra.exec;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class SqlExecutorCopyTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Test
    @DisplayName("缓存快照深拷贝: 列、行、样式与索引均不共享可变对象")
    void copyExecutionResultDoesNotShareMutableState() throws Exception {
        ColumnMeta column = new ColumnMeta("name", "姓名", "VARCHAR");
        List<List<Object>> rows = new ArrayList<>();
        rows.add(new ArrayList<>(List.of((Object) "张三")));

        JsonNode styleDef = JSON.readTree("{\"color\":\"red\"}");
        List<JsonNode> styleDefs = new ArrayList<>(List.of(styleDef));
        int[] styleIndex = new int[]{0, 0};
        List<int[]> styleIndexes = new ArrayList<>(List.of(styleIndex));
        Map<String, List<int[]>> cellStyles = new LinkedHashMap<>();
        cellStyles.put("name", styleIndexes);

        ExecutionResult source = new ExecutionResult(
            new ArrayList<>(List.of(column)),
            rows,
            1,
            12L,
            "SELECT name FROM t"
        );
        source.setStyleDefs(styleDefs);
        source.setCellStyles(cellStyles);

        ExecutionResult copy = SqlExecutor.copyExecutionResult(source);

        assertThat(copy).isNotSameAs(source);
        assertThat(copy.getColumns()).isNotSameAs(source.getColumns());
        assertThat(copy.getColumns().get(0)).isNotSameAs(source.getColumns().get(0));
        assertThat(copy.getRows()).isNotSameAs(source.getRows());
        assertThat(copy.getRows().get(0)).isNotSameAs(source.getRows().get(0));
        assertThat(copy.getStyleDefs()).isNotSameAs(source.getStyleDefs());
        assertThat(copy.getStyleDefs().get(0)).isNotSameAs(source.getStyleDefs().get(0));
        assertThat(copy.getCellStyles()).isNotSameAs(source.getCellStyles());
        assertThat(copy.getCellStyles().get("name")).isNotSameAs(source.getCellStyles().get("name"));
        assertThat(copy.getCellStyles().get("name").get(0))
            .isNotSameAs(source.getCellStyles().get("name").get(0));

        copy.getColumns().get(0).setLabel("副本列");
        copy.getRows().get(0).set(0, "李四");
        ((ObjectNode) copy.getStyleDefs().get(0)).put("color", "blue");
        copy.getCellStyles().get("name").get(0)[1] = 9;

        assertThat(source.getColumns().get(0).getLabel()).isEqualTo("姓名");
        assertThat(source.getRows().get(0).get(0)).isEqualTo("张三");
        assertThat(source.getStyleDefs().get(0).get("color").asText()).isEqualTo("red");
        assertThat(source.getCellStyles().get("name").get(0)).containsExactly(0, 0);
    }
}
