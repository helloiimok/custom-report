/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.security;

import com.customreport.common.SecretPolicy;
import com.customreport.common.TenantContext;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Component
public class JwtUtil {

    @Value("${jwt.secret}")
    private String secret;

    @Value("${jwt.expire-minutes}")
    private long expireMinutes;

    private SecretKey key;

    @PostConstruct
    public void init() {
        SecretPolicy.requireSecret("JWT_SECRET", secret, 32);
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        log.info("JWT 密钥初始化完成，密钥长度: {} 字符", secret.length());
    }

    public String generate(Long userId, String username, List<String> roles, int permissionVersion) {
        return generate(userId, username, roles, permissionVersion,
            TenantContext.DEFAULT_TENANT_ID, TenantContext.DEFAULT_TENANT_CODE);
    }

    public String generate(Long userId, String username, List<String> roles, int permissionVersion,
                           long tenantId, String tenantCode) {
        Map<String, Object> claims = new HashMap<>();
        claims.put("userId", userId);
        claims.put("username", username);
        claims.put("roles", roles);
        claims.put("pv", permissionVersion);
        claims.put("tenantId", tenantId);
        claims.put("tenantCode", tenantCode);
        Date now = new Date();
        Date exp = new Date(now.getTime() + expireMinutes * 60_000L);
        return Jwts.builder()
                .claims(claims)
                .subject(String.valueOf(userId))
                .issuedAt(now)
                .expiration(exp)
                .signWith(key)
                .compact();
    }

    /** 兼容旧调用方: permissionVersion 默认 0 */
    public String generate(Long userId, String username, List<String> roles) {
        return generate(userId, username, roles, 0);
    }

    public String generate(Long userId, String username, List<String> roles,
                           long tenantId, String tenantCode) {
        return generate(userId, username, roles, 0, tenantId, tenantCode);
    }

    public Claims parse(String token) {
        return Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
    }

    /** 从 Claims 提取权限版本号, 缺失视为 0 (兼容旧 token) */
    public int parsePermissionVersion(Claims claims) {
        Object pv = claims.get("pv");
        if (pv == null) return 0;
        if (pv instanceof Number n) return n.intValue();
        return Integer.parseInt(pv.toString());
    }

    /** 旧 token 没有租户声明，兼容映射到默认租户。 */
    public long parseTenantId(Claims claims) {
        Object value = claims.get("tenantId");
        if (value == null) return TenantContext.DEFAULT_TENANT_ID;
        if (value instanceof Number n) return n.longValue();
        return Long.parseLong(value.toString());
    }

    public String parseTenantCode(Claims claims) {
        String value = claims.get("tenantCode", String.class);
        return value == null || value.isBlank() ? TenantContext.DEFAULT_TENANT_CODE : value;
    }

    public long getExpireMinutes() {
        return expireMinutes;
    }

    public boolean isValid(String token) {
        try {
            parse(token);
            return true;
        } catch (Exception e) {
            log.debug("JWT 解析失败：{}", e.getMessage());
            return false;
        }
    }
}
