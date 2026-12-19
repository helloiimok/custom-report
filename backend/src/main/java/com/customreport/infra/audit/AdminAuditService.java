/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.infra.audit;

import com.customreport.common.BizException;
import com.customreport.infra.web.ClientIpResolver;
import com.customreport.security.LoginUser;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

/**
 * 管理操作审计入口。调用方必须只传入安全摘要，禁止传入密码、密钥或连接地址。
 */
@Service
@RequiredArgsConstructor
public class AdminAuditService {

    private final AuditService auditService;
    private final ClientIpResolver ipResolver;

    public void success(String action, String resourceType, Long resourceId, String resourceName,
                        Object payload, long start, HttpServletRequest request) {
        Actor actor = currentActor();
        auditService.logSync(
            actor.userId(),
            actor.username(),
            action,
            resourceType,
            resourceId,
            resourceName,
            resolveIp(request),
            resolveUserAgent(request),
            payload,
            true,
            null,
            durationMs(start)
        );
    }

    public void failure(String action, String resourceType, Long resourceId, String resourceName,
                        Object payload, Throwable error, long start, HttpServletRequest request) {
        Actor actor = currentActor();
        auditService.logFailureIndependent(
            actor.userId(),
            actor.username(),
            action,
            resourceType,
            resourceId,
            resourceName,
            resolveIp(request),
            resolveUserAgent(request),
            payload,
            errorSummary(error),
            durationMs(start)
        );
    }

    static String errorSummary(Throwable error) {
        if (error == null) return "操作失败[未知异常]";
        if (error instanceof BizException bizException) {
            return "业务异常[code=" + bizException.getCode() + "]";
        }
        if (error instanceof DataAccessException) return "数据访问异常";
        if (error instanceof IllegalArgumentException) return "参数异常";
        return "操作失败[" + error.getClass().getSimpleName() + "]";
    }

    private int durationMs(long start) {
        return (int) Math.min(Integer.MAX_VALUE, System.currentTimeMillis() - start);
    }

    private String resolveIp(HttpServletRequest request) {
        return request == null ? null : ipResolver.resolve(request);
    }

    private String resolveUserAgent(HttpServletRequest request) {
        return request == null ? null : request.getHeader("User-Agent");
    }

    private Actor currentActor() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof LoginUser user) {
            return new Actor(user.getUserId(), user.getUsername());
        }
        if (auth != null && auth.getPrincipal() instanceof MachineAuditPrincipal principal) {
            return new Actor(null, principal.auditUsername());
        }
        return new Actor(null, null);
    }

    private record Actor(Long userId, String username) {
    }
}
