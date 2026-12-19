/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.unit;

import com.customreport.common.BizException;
import com.customreport.module.cellstyle.entity.ReportColumnStyle;
import com.customreport.module.cellstyle.mapper.ReportColumnStyleMapper;
import com.customreport.module.cellstyle.service.ReportColumnStyleService;
import com.customreport.module.report.mapper.ReportDefinitionMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * ReportColumnStyleService CRUD 单测 (任务 2.2)
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ReportColumnStyleServiceTest {

    private static final String AST = "{\"n\":\"cmp\",\"op\":\"<\"}";
    private static final String STYLE = "{\"color\":\"#f56c6c\"}";

    @Mock
    private ReportColumnStyleMapper mapper;
    @Mock
    private ReportDefinitionMapper defMapper;

    @InjectMocks
    private ReportColumnStyleService service;

    private ReportColumnStyle validReq() {
        ReportColumnStyle r = new ReportColumnStyle();
        r.setTargetColumn("性别");
        r.setConditionJson(AST);
        r.setStyleJson(STYLE);
        return r;
    }

    @Test
    @DisplayName("创建: priority 缺省追加到末尾, enabled 缺省 true, 时间戳写入")
    void createAppendsPriorityAndDefaults() {
        when(defMapper.selectById(41L)).thenReturn(new com.customreport.module.report.entity.ReportDefinition());
        when(mapper.selectByReportId(41L)).thenReturn(List.of(
                reqWithPriority(0), reqWithPriority(2)));

        ReportColumnStyle created = service.create(41L, validReq());

        ArgumentCaptor<ReportColumnStyle> cap = ArgumentCaptor.forClass(ReportColumnStyle.class);
        verify(mapper).insert(cap.capture());
        ReportColumnStyle saved = cap.getValue();
        assertThat(saved.getPriority()).isEqualTo(3);      // 现有最大 2 + 1
        assertThat(saved.getEnabled()).isTrue();
        assertThat(saved.getCreatedAt()).isNotNull();
        assertThat(saved.getUpdatedAt()).isNotNull();
        assertThat(saved.getReportId()).isEqualTo(41L);
        assertThat(created.getTargetColumn()).isEqualTo("性别");
    }

    @Test
    @DisplayName("创建: 显式 priority 时按传入值使用")
    void createUsesExplicitPriority() {
        when(defMapper.selectById(41L)).thenReturn(new com.customreport.module.report.entity.ReportDefinition());
        ReportColumnStyle req = validReq();
        req.setPriority(0);
        req.setEnabled(false);

        service.create(41L, req);

        ArgumentCaptor<ReportColumnStyle> cap = ArgumentCaptor.forClass(ReportColumnStyle.class);
        verify(mapper).insert(cap.capture());
        assertThat(cap.getValue().getPriority()).isZero();
        assertThat(cap.getValue().getEnabled()).isFalse();
    }

    @Test
    @DisplayName("创建: 报表不存在 -> 404, 不落库")
    void createRejectsMissingReport() {
        when(defMapper.selectById(999L)).thenReturn(null);
        assertThatThrownBy(() -> service.create(999L, validReq()))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("报表不存在");
        verify(mapper, never()).insert(any());
    }

    @Test
    @DisplayName("创建: 目标列为空 -> 400")
    void createRejectsBlankTargetColumn() {
        when(defMapper.selectById(41L)).thenReturn(new com.customreport.module.report.entity.ReportDefinition());
        ReportColumnStyle req = validReq();
        req.setTargetColumn("  ");
        assertThatThrownBy(() -> service.create(41L, req))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("目标列");
        verify(mapper, never()).insert(any());
    }

    @Test
    @DisplayName("创建: 条件不是合法 JSON -> 400")
    void createRejectsMalformedCondition() {
        when(defMapper.selectById(41L)).thenReturn(new com.customreport.module.report.entity.ReportDefinition());
        ReportColumnStyle req = validReq();
        req.setConditionJson("收入 < < 1000");
        assertThatThrownBy(() -> service.create(41L, req))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("条件");
        verify(mapper, never()).insert(any());
    }

    @Test
    @DisplayName("创建: 条件是 JSON 但不是对象(数组) -> 400")
    void createRejectsNonObjectCondition() {
        when(defMapper.selectById(41L)).thenReturn(new com.customreport.module.report.entity.ReportDefinition());
        ReportColumnStyle req = validReq();
        req.setConditionJson("[1,2,3]");
        assertThatThrownBy(() -> service.create(41L, req))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("JSON 对象");
        verify(mapper, never()).insert(any());
    }

    @Test
    @DisplayName("创建: 样式为空 -> 400")
    void createRejectsEmptyStyle() {
        when(defMapper.selectById(41L)).thenReturn(new com.customreport.module.report.entity.ReportDefinition());
        ReportColumnStyle req = validReq();
        req.setStyleJson(null);
        assertThatThrownBy(() -> service.create(41L, req))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("样式");
        verify(mapper, never()).insert(any());
    }

    @Test
    @DisplayName("更新: 跨报表操作他人规则 -> 404, 不更新")
    void updateRejectsForeignRule() {
        ReportColumnStyle existing = validReq();
        existing.setId(7L);
        existing.setReportId(54L);          // 规则属于报表54
        when(mapper.selectById(7L)).thenReturn(existing);

        assertThatThrownBy(() -> service.update(41L, 7L, validReq()))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("不存在");
        verify(mapper, never()).updateById(any());
    }

    @Test
    @DisplayName("更新: 正常路径字段与 enabled/priority 生效")
    void updateAppliesFields() {
        ReportColumnStyle existing = validReq();
        existing.setId(7L);
        existing.setReportId(41L);
        existing.setPriority(0);
        when(mapper.selectById(7L)).thenReturn(existing);

        ReportColumnStyle req = validReq();
        req.setConditionJson("{\"n\":\"cmp\",\"op\":\">\"}");
        req.setPriority(5);
        req.setEnabled(false);
        service.update(41L, 7L, req);

        ArgumentCaptor<ReportColumnStyle> cap = ArgumentCaptor.forClass(ReportColumnStyle.class);
        verify(mapper).updateById(cap.capture());
        assertThat(cap.getValue().getConditionJson()).contains(">");
        assertThat(cap.getValue().getPriority()).isEqualTo(5);
        assertThat(cap.getValue().getEnabled()).isFalse();
        assertThat(cap.getValue().getUpdatedAt()).isNotNull();
    }

    @Test
    @DisplayName("删除: 跨报表 -> 404; 正常 -> deleteById")
    void deleteChecksOwnershipThenDeletes() {
        ReportColumnStyle existing = validReq();
        existing.setId(7L);
        existing.setReportId(54L);
        when(mapper.selectById(7L)).thenReturn(existing);

        assertThatThrownBy(() -> service.delete(41L, 7L))
                .isInstanceOf(BizException.class);
        verify(mapper, never()).deleteById(any(java.io.Serializable.class));

        when(mapper.selectById(7L)).thenReturn(existing);
        // 归属正确时
        existing.setReportId(41L);
        service.delete(41L, 7L);
        verify(mapper).deleteById(7L);
    }

    @Test
    @DisplayName("列表: 报表存在时按 mapper 顺序返回 (ORDER BY priority 由 mapper SQL 保证)")
    void listDelegatesToMapper() {
        when(defMapper.selectById(41L)).thenReturn(new com.customreport.module.report.entity.ReportDefinition());
        List<ReportColumnStyle> ordered = List.of(reqWithPriority(0), reqWithPriority(1));
        when(mapper.selectByReportId(41L)).thenReturn(ordered);

        assertThat(service.list(41L)).hasSize(2);
        verify(mapper).selectByReportId(41L);
    }

    private ReportColumnStyle reqWithPriority(int p) {
        ReportColumnStyle r = validReq();
        r.setPriority(p);
        return r;
    }
}
