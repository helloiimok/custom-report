/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.unit;

import com.customreport.common.BizException;
import com.customreport.infra.audit.AuditService;
import com.customreport.module.exporttask.entity.ExportTask;
import com.customreport.module.exporttask.mapper.ExportTaskMapper;
import com.customreport.module.exporttask.service.ExportTaskService;
import com.customreport.module.permission.service.PermissionService;
import com.customreport.module.report.entity.ReportDefinition;
import com.customreport.module.report.mapper.ReportDefinitionMapper;
import com.customreport.security.LoginUser;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("ExportTaskService - 导出任务资源授权")
class ExportTaskServiceTest {

    @Mock private ExportTaskMapper taskMapper;
    @Mock private ReportDefinitionMapper reportMapper;
    @Mock private PermissionService permissionService;
    @Mock private AuditService auditService;

    private ExportTaskService service;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        service = new ExportTaskService(taskMapper, reportMapper, permissionService, objectMapper, auditService);
        ReflectionTestUtils.setField(service, "retentionHours", 24);
        when(permissionService.visibleCategoryIds()).thenReturn(Set.of(10L));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private void login(Long userId, String username, String... roles) {
        LoginUser user = new LoginUser(userId, username, "n/a", List.of(roles), true);
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(user, null, user.getAuthorities()));
    }

    private ExportTask task(Long id, Long ownerId) {
        ExportTask t = new ExportTask();
        t.setId(id);
        t.setUserId(ownerId);
        t.setReportName("销售报表");
        t.setStatus("success");
        return t;
    }

    private ReportDefinition report(Long id) {
        ReportDefinition d = new ReportDefinition();
        d.setId(id);
        d.setName("销售报表");
        d.setCategoryId(10L);
        d.setIsComposite(false);
        return d;
    }

    @Nested
    @DisplayName("详情与下载资源授权")
    class AuthorizationTests {

        @Test
        @DisplayName("所有者可以访问自己的任务")
        void ownerCanAccess() {
            login(7L, "alice", "REPORT_USER");
            when(taskMapper.selectById(100L)).thenReturn(task(100L, 7L));

            assertThat(service.getAuthorized(100L).getUserId()).isEqualTo(7L);
            verifyNoInteractions(auditService);
        }

        @Test
        @DisplayName("普通用户访问他人任务返回 404，不能枚举资源")
        void otherUserGetsNotFound() {
            login(7L, "alice", "REPORT_USER");
            when(taskMapper.selectById(100L)).thenReturn(task(100L, 8L));

            assertThatThrownBy(() -> service.getAuthorized(100L))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).getCode()).isEqualTo(404))
                .hasMessage("导出任务不存在或无权访问");
            verifyNoInteractions(auditService);
        }

        @Test
        @DisplayName("匿名用户不能访问任务")
        void anonymousRejected() {
            when(taskMapper.selectById(100L)).thenReturn(task(100L, 7L));

            assertThatThrownBy(() -> service.getAuthorized(100L))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).getCode()).isEqualTo(401));
        }

        @Test
        @DisplayName("不存在的任务返回 404")
        void missingTaskGetsNotFound() {
            login(7L, "alice", "REPORT_USER");
            when(taskMapper.selectById(404L)).thenReturn(null);

            assertThatThrownBy(() -> service.getAuthorized(404L))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).getCode()).isEqualTo(404));
        }

        @Test
        @DisplayName("管理员可以访问他人任务并记录审计")
        void adminCanAccessAndAudit() {
            login(1L, "admin", "SUPER_ADMIN");
            when(taskMapper.selectById(100L)).thenReturn(task(100L, 8L));

            assertThat(service.getAuthorized(100L).getUserId()).isEqualTo(8L);

            ArgumentCaptor<Object> payload = ArgumentCaptor.forClass(Object.class);
            verify(auditService).log(eq(1L), eq("admin"), eq("EXPORT_TASK_ADMIN_ACCESS"),
                eq("export_task"), eq(100L), eq("销售报表"), isNull(), isNull(),
                payload.capture(), eq(true), isNull(), eq(0));
            assertThat(((Map<?, ?>) payload.getValue()).get("ownerUserId")).isEqualTo(8L);
        }
    }

    @Nested
    @DisplayName("提交与去重隔离")
    class SubmitTests {

        @Test
        @DisplayName("去重查询必须带当前用户 ID")
        void dedupScopedToCurrentUser() {
            login(7L, "alice", "REPORT_USER");
            when(reportMapper.selectById(10L)).thenReturn(report(10L));
            java.io.File file = new java.io.File("/tmp/export-task-test-file");
            ExportTask completed = task(100L, 7L);
            completed.setFilePath(file.getAbsolutePath());
            try {
                file.createNewFile();
                when(taskMapper.findCompleted(eq(10L), anyString(), eq("xlsx"), eq(7L), any(LocalDateTime.class)))
                    .thenReturn(completed);
                assertThat(service.submit(10L, "xlsx", Map.of("month", "10"))).isEqualTo(100L);
                verify(taskMapper).findCompleted(eq(10L), anyString(), eq("xlsx"), eq(7L), any(LocalDateTime.class));
            } catch (java.io.IOException e) {
                throw new AssertionError(e);
            } finally {
                file.delete();
            }
        }

        @Test
        @DisplayName("去重身份包含规范化表头配置")
        void dedupIdentityIncludesHeaderConfig() {
            String compact = "{\"nodes\":[{\"columnName\":\"amount\",\"label\":\"金额\"}]}";
            String differentLabel = "{\"nodes\":[{\"columnName\":\"amount\",\"label\":\"销售额\"}]}";

            String baseHash = ExportTaskService.calcParamHash(Map.of("month", "10"), compact, objectMapper);

            assertThat(ExportTaskService.calcParamHash(Map.of("month", "10"), differentLabel, objectMapper))
                .isNotEqualTo(baseHash);
            assertThat(ExportTaskService.calcParamHash(Map.of("month", "10"), null, objectMapper))
                .isNotEqualTo(baseHash);
        }

        @Test
        @DisplayName("格式大小写归一化后再去重和落库")
        void formatIsNormalizedBeforeDedup() {
            login(7L, "alice", "REPORT_USER");
            when(reportMapper.selectById(10L)).thenReturn(report(10L));
            when(taskMapper.findCompleted(eq(10L), anyString(), eq("pdf"), eq(7L), any(LocalDateTime.class)))
                .thenReturn(null);
            when(taskMapper.findUserActive(7L)).thenReturn(null);
            when(taskMapper.findRunning(10L, 7L)).thenReturn(null);
            when(taskMapper.insert(any(ExportTask.class))).thenAnswer(invocation -> {
                ExportTask saved = invocation.getArgument(0);
                saved.setId(200L);
                assertThat(saved.getFormat()).isEqualTo("pdf");
                return 1;
            });

            assertThat(service.submit(10L, " PDF ", Map.of())).isEqualTo(200L);
            verify(taskMapper).findCompleted(eq(10L), anyString(), eq("pdf"), eq(7L), any(LocalDateTime.class));
        }

        @Test
        @DisplayName("不支持的导出格式返回 400")
        void unsupportedFormatRejected() {
            login(7L, "alice", "REPORT_USER");
            when(reportMapper.selectById(10L)).thenReturn(report(10L));

            assertThatThrownBy(() -> service.submit(10L, "html", Map.of()))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).getCode()).isEqualTo(400));
        }

        @Test
        @DisplayName("非法表头配置返回 400，不创建静默降级任务")
        void invalidHeaderConfigRejected() {
            login(7L, "alice", "REPORT_USER");
            when(reportMapper.selectById(10L)).thenReturn(report(10L));

            assertThatThrownBy(() -> service.submit(10L, "xlsx", Map.of(), "{not-json"))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).getCode()).isEqualTo(400));
            verify(taskMapper, never()).insert(any(ExportTask.class));
        }

        @Test
        @DisplayName("同一报表的运行互斥按用户隔离")
        void runningMutualExclusionScopedToUser() {
            login(7L, "alice", "REPORT_USER");
            when(reportMapper.selectById(10L)).thenReturn(report(10L));
            when(taskMapper.findCompleted(eq(10L), anyString(), eq("pdf"), eq(7L), any(LocalDateTime.class)))
                .thenReturn(null);
            when(taskMapper.findUserActive(7L)).thenReturn(null);
            when(taskMapper.findRunning(10L, 7L)).thenReturn(task(101L, 7L));

            assertThatThrownBy(() -> service.submit(10L, "pdf", Map.of()))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("该报表已有导出任务正在处理");
            verify(taskMapper).findRunning(10L, 7L);
        }
    }
}
