/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.infra.audit;

import com.customreport.common.TenantContext;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuditService {

    private final JdbcTemplate jdbcTemplate;
    /** 使用 Spring 配置的 ObjectMapper，确保 LocalDateTime 等 Java 8 时间类型可被序列化。 */
    private final ObjectMapper objectMapper;

    /**
     * 非管理操作审计。异步写入，失败只记录应用日志，避免审计系统故障影响报表查询。
     */
    @Async
    public void log(Long userId, String username, String action,
                    String resourceType, Long resourceId, String resourceName,
                    String ip, String userAgent, Object payload,
                    boolean success, String errorMessage, int durationMs) {
        try {
            write(userId, username, action, resourceType, resourceId, resourceName,
                ip, userAgent, payload, success, errorMessage, durationMs);
        } catch (Exception e) {
            log.warn("写审计日志失败: {}", e.getClass().getSimpleName());
        }
    }

    /**
     * 管理操作成功审计。加入调用方事务，业务写入与审计必须同时提交。
     */
    @Transactional(propagation = Propagation.REQUIRED)
    public void logSync(Long userId, String username, String action,
                        String resourceType, Long resourceId, String resourceName,
                        String ip, String userAgent, Object payload,
                        boolean success, String errorMessage, int durationMs) {
        write(userId, username, action, resourceType, resourceId, resourceName,
            ip, userAgent, payload, success, errorMessage, durationMs);
    }

    /**
     * 管理操作失败审计。使用独立事务，确保业务回滚后仍保留失败痕迹。
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void logFailureIndependent(Long userId, String username, String action,
                                      String resourceType, Long resourceId, String resourceName,
                                      String ip, String userAgent, Object payload,
                                      String errorMessage, int durationMs) {
        write(userId, username, action, resourceType, resourceId, resourceName,
            ip, userAgent, payload, false, errorMessage, durationMs);
    }

    private void write(Long userId, String username, String action,
                       String resourceType, Long resourceId, String resourceName,
                       String ip, String userAgent, Object payload,
                       boolean success, String errorMessage, int durationMs) {
        try {
            ObjectNode reqJson = payload == null ? objectMapper.createObjectNode()
                    : objectMapper.valueToTree(payload).deepCopy();
            String payloadJson = payload == null ? null : objectMapper.writeValueAsString(reqJson);
            jdbcTemplate.update(com.customreport.common.JsonbSqlUtil.jsonb(
                "INSERT INTO audit_log (tenant_id, user_id, username, action, resource_type, resource_id, resource_name, ip, user_agent, request_payload, status, error_message, duration_ms, created_at) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?, ?, ?)"),
                TenantContext.requireTenantId(), userId, username, action, resourceType,
                resourceId, resourceName, ip, userAgent,
                payloadJson, success ? 1 : 0, errorMessage, durationMs, LocalDateTime.now()
            );
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("审计日志序列化失败", e);
        }
    }
}
