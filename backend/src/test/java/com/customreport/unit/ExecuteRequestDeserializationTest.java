/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.unit;

import com.customreport.module.report.dto.ExecuteRequest;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** ExecuteRequest 扩展字段（filters/filterLogic）的反序列化向后兼容测试。 */
class ExecuteRequestDeserializationTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void emptyPayloadKeepsFiltersNullAndFilterLogicNull() throws Exception {
        // 旧调用方完全不传新字段 -> filters/filterLogic 必须为 null，保持 legacy 行为
        ExecuteRequest req = mapper.readValue("{}", ExecuteRequest.class);
        assertNull(req.getFilters(), "legacy 调用方不应被新字段干扰");
        assertNull(req.getFilterLogic());
        assertNull(req.getParams());
        assertNull(req.getOffset());
    }

    @Test
    void filtersListRoundTrips() throws Exception {
        String json = "{\"filters\":[{\"field\":\"户主姓名\",\"op\":\"=\",\"value\":\"张三\"}," +
                      "{\"field\":\"性别\",\"op\":\"IS NULL\",\"value\":\"\"}]," +
                      "\"filterLogic\":\"OR\"}";
        ExecuteRequest req = mapper.readValue(json, ExecuteRequest.class);
        assertNotNull(req.getFilters());
        assertEquals(2, req.getFilters().size());
        assertEquals("户主姓名", req.getFilters().get(0).getField());
        assertEquals("=", req.getFilters().get(0).getOp());
        assertEquals("张三", req.getFilters().get(0).getValue());
        assertEquals("IS NULL", req.getFilters().get(1).getOp());
        assertEquals("OR", req.getFilterLogic());
    }

    @Test
    void explicitEmptyFiltersIsEmpty() throws Exception {
        // 调用方传 filters: [] 表示"显式不使用"，等同于 null，legacy 路径
        ExecuteRequest req = mapper.readValue("{\"filters\":[]}", ExecuteRequest.class);
        assertNotNull(req.getFilters());
        assertTrue(req.getFilters().isEmpty());
    }
}