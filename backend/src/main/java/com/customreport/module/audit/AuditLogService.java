/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.audit;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.customreport.common.PageResult;
import com.customreport.module.audit.dto.AuditLogVO;
import com.customreport.module.audit.entity.AuditLog;
import com.customreport.module.audit.mapper.AuditLogMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.sql.Clob;
import java.sql.SQLException;
import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class AuditLogService {

    private final AuditLogMapper mapper;

    @Transactional(readOnly = true)
    public PageResult<AuditLogVO> page(long pageNum, long pageSize, String username, String action,
                                        Integer status, String resourceType, String ip) {
        Page<AuditLog> p = new Page<>(pageNum, pageSize);
        LambdaQueryWrapper<AuditLog> w = new LambdaQueryWrapper<>();
        if (username != null && !username.isBlank()) w.like(AuditLog::getUsername, username);
        if (action != null && !action.isBlank()) w.eq(AuditLog::getAction, action);
        if (status != null) w.eq(AuditLog::getStatus, status);
        if (resourceType != null && !resourceType.isBlank()) w.eq(AuditLog::getResourceType, resourceType);
        if (ip != null && !ip.isBlank()) w.eq(AuditLog::getIp, ip);
        w.orderByDesc(AuditLog::getId);
        Page<AuditLog> result = mapper.selectPage(p, w);
        List<AuditLogVO> vos = result.getRecords().stream().map(this::toVO).collect(Collectors.toList());
        return new PageResult<>(vos, result.getTotal(), pageNum, pageSize);
    }

    private AuditLogVO toVO(AuditLog a) {
        AuditLogVO v = new AuditLogVO();
        BeanUtils.copyProperties(a, v);
        v.setRequestPayload(normalizePayload(a.getRequestPayload()));
        return v;
    }

    /**
     * Oracle JDBC 会把 audit_log.request_payload 的 CLOB 读成 oracle.sql.CLOB，
     * 直接交给 Jackson 会沿 physicalConnection 产生自引用循环。统一转成文本。
     */
    static Object normalizePayload(Object payload) {
        if (payload == null || payload instanceof String
                || payload instanceof Number || payload instanceof Boolean) {
            return payload;
        }
        if (payload instanceof Clob clob) {
            try {
                long length = clob.length();
                return length == 0 ? "" : clob.getSubString(1, (int) Math.min(length, Integer.MAX_VALUE));
            } catch (SQLException e) {
                return null;
            }
        }
        if (payload instanceof byte[] bytes) {
            return new String(bytes, StandardCharsets.UTF_8);
        }
        return payload;
    }
}
