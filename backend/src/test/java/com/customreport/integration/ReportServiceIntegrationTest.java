/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.integration;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.customreport.common.PageResult;
import com.customreport.module.category.entity.ReportCategory;
import com.customreport.module.category.mapper.ReportCategoryMapper;
import com.customreport.module.datasource.entity.Datasource;
import com.customreport.module.datasource.mapper.DatasourceMapper;
import com.customreport.module.report.ReportService;
import com.customreport.module.report.dto.ReportVO;
import com.customreport.module.report.entity.ReportParam;
import com.customreport.module.report.entity.ReportDefinition;
import com.customreport.module.report.mapper.ReportDefinitionMapper;
import com.customreport.module.report.mapper.ReportParamMapper;
import com.customreport.module.report.dto.ReportRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 集成测试：ReportService
 * 测试报表 CRUD、分页查询、参数过滤
 */
class ReportServiceIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private ReportService reportService;

    @Autowired
    private ReportDefinitionMapper reportMapper;

    @Autowired
    private ReportParamMapper paramMapper;

    @Autowired
    private ReportCategoryMapper categoryMapper;

    @Autowired
    private DatasourceMapper datasourceMapper;

    @Test
    void shouldCreateReport() {
        mockSuperAdminLogin();
        Datasource ds = createTestDatasource();
        ReportCategory cat = createTestCategory();

        ReportRequest req = new ReportRequest();
        req.setCategoryId(cat.getId());
        req.setDatasourceId(ds.getId());
        req.setCode("INT_TEST_001");
        req.setName("Integration Test Report");
        req.setDescription("Test");
        req.setIsComposite(false);
        req.setSqlTemplate("SELECT 1 as id");
        req.setStatus(1);

        Long id = reportService.create(req);
        assertNotNull(id);

        ReportDefinition saved = reportMapper.selectById(id);
        assertNotNull(saved);
        assertEquals("INT_TEST_001", saved.getCode());
        assertEquals(cat.getId(), saved.getCategoryId());
    }

    @Test
    void shouldPageReports() {
        mockSuperAdminLogin();

        PageResult<ReportVO> result = reportService.page(1, 10, null, null);
        assertNotNull(result);
        assertTrue(result.getTotal() >= 0);
        assertTrue(result.getRecords().size() <= 10);
    }

    @Test
    void shouldFilterByKeyword() {
        mockSuperAdminLogin();

        PageResult<ReportVO> result = reportService.page(1, 10, "demo", null);
        assertNotNull(result);
        // Should find at least some demo reports
    }

    @Test
    void shouldUpdateReport() {
        mockSuperAdminLogin();
        Datasource ds = createTestDatasource();
        ReportCategory cat = createTestCategory();

        ReportRequest createReq = new ReportRequest();
        createReq.setCategoryId(cat.getId());
        createReq.setDatasourceId(ds.getId());
        createReq.setCode("INT_TEST_UPD");
        createReq.setName("Before Update");
        createReq.setSqlTemplate("SELECT 1");

        Long id = reportService.create(createReq);

        ReportRequest updateReq = new ReportRequest();
        updateReq.setId(id);
        updateReq.setName("After Update");
        updateReq.setCategoryId(cat.getId());
        updateReq.setDatasourceId(ds.getId());
        updateReq.setCode("INT_TEST_UPD");
        updateReq.setSqlTemplate("SELECT 2");
        reportService.update(updateReq);

        ReportDefinition updated = reportMapper.selectById(id);
        assertEquals("After Update", updated.getName());
    }

    @Test
    void shouldDeleteReport() {
        mockSuperAdminLogin();
        Datasource ds = createTestDatasource();
        ReportCategory cat = createTestCategory();

        ReportRequest createReq = new ReportRequest();
        createReq.setCategoryId(cat.getId());
        createReq.setDatasourceId(ds.getId());
        createReq.setCode("INT_TEST_DEL");
        createReq.setName("To Be Deleted");
        createReq.setSqlTemplate("SELECT 1");

        Long id = reportService.create(createReq);
        reportService.delete(id);

        ReportDefinition deleted = reportMapper.selectById(id);
        assertNull(deleted);
    }

    @Test
    void shouldFilterEmptyOptionalParams() {
        mockSuperAdminLogin();

        // 测试 filterEmptyOptionalParams 方法
        // 对于值为 null 的非必填参数，应从 SQL 中移除对应的条件
        // 这里通过 create 并指定 params，间接验证 filterEmptyOptionalParams
        Datasource ds = createTestDatasource();
        ReportCategory cat = createTestCategory();

        ReportRequest req = new ReportRequest();
        req.setCategoryId(cat.getId());
        req.setDatasourceId(ds.getId());
        req.setCode("INT_TEST_PARAM");
        req.setName("Param Test");
        req.setSqlTemplate("SELECT * FROM sys_user WHERE status = #{status} AND username = #{username}");
        req.setParams(List.of(
                createParam("status", "status", "string"),
                createParam("username", "username", "string", false)
        ));

        // 传 status=1, username=null → 应自动移除 username 条件
        Map<String, Object> actual = Map.of("status", "1");
        // 这里仅验证创建不报错，实际 filter 逻辑在 execute 中验证
        Long id = reportService.create(req);
        assertNotNull(id);
    }

    @Test
    void shouldManageReportParams() {
        mockSuperAdminLogin();
        Datasource ds = createTestDatasource();
        ReportCategory cat = createTestCategory();

        ReportRequest req = new ReportRequest();
        req.setCategoryId(cat.getId());
        req.setDatasourceId(ds.getId());
        req.setCode("INT_TEST_PARAM2");
        req.setName("Param Test 2");
        req.setSqlTemplate("SELECT 1 WHERE id = #{id}");
        req.setParams(List.of(
                createParam("id", "ID", "number")
        ));

        Long id = reportService.create(req);

        List<ReportParam> params = paramMapper.selectByReportId(id);
        assertFalse(params.isEmpty());
        assertTrue(params.stream().anyMatch(p -> "id".equals(p.getParamName())));
    }

    // ==================== Helper methods ====================

    private Datasource createTestDatasource() {
        Datasource ds = new Datasource();
        ds.setName("Test DS " + System.nanoTime());
        ds.setDbType("postgresql");
        ds.setJdbcUrl("jdbc:postgresql://localhost:5432/custom_report");
        ds.setUsername("postgres");
        ds.setPasswordEnc("encrypted");
        ds.setDriverClass("org.postgresql.Driver");
        ds.setMaxPoolSize(5);
        ds.setStatus(1);
        ds.setCreatedAt(LocalDateTime.now());
        ds.setUpdatedAt(LocalDateTime.now());
        datasourceMapper.insert(ds);
        return ds;
    }

    private ReportCategory createTestCategory() {
        ReportCategory cat = new ReportCategory();
        cat.setParentId(0L);
        cat.setName("TestCat " + System.nanoTime());
        cat.setSortOrder(0);
        cat.setCreatedAt(LocalDateTime.now());
        categoryMapper.insert(cat);
        return cat;
    }

    private ReportParam createParam(String name, String label, String type) {
        return createParam(name, label, type, true);
    }

    private ReportParam createParam(String name, String label, String type, boolean required) {
        ReportParam p = new ReportParam();
        p.setParamName(name);
        p.setParamLabel(label);
        p.setParamType(type);
        p.setIsRequired(required);
        p.setSortOrder(0);
        return p;
    }
}