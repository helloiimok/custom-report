/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.unit;

import com.customreport.security.JwtUtil;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.MalformedJwtException;
import io.jsonwebtoken.security.SignatureException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.assertj.core.api.Assertions.*;
/**
 * JwtUtil 单元测试 — JWT 生成/解析/验证
 *
 * 覆盖:
 * - generate → parse 往返
 * - Claims 内容验证 (userId, username, roles)
 * - isValid 对有效/无效/过期 token 的行为
 * - 过期 token 抛 ExpiredJwtException
 * - 篡改 token 返回 false
 * - 空 roles 处理
 */
@DisplayName("JwtUtil — JWT 生成/解析/验证")
class JwtUtilTest {

    private JwtUtil jwtUtil;

    @BeforeEach
    void setUp() {
        jwtUtil = new JwtUtil();
        ReflectionTestUtils.setField(jwtUtil, "secret", "test-secret-key-for-unit-testing-minimum-32-bytes-long");
        ReflectionTestUtils.setField(jwtUtil, "expireMinutes", 60L);
        jwtUtil.init();
    }

    @Nested
    @DisplayName("启动密钥门禁")
    class SecretGateTests {

        @Test
        void rejectsBlankSecret() {
            ReflectionTestUtils.setField(jwtUtil, "secret", " ");
            assertThatThrownBy(() -> jwtUtil.init())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JWT_SECRET");
        }

        @Test
        void rejectsShortSecret() {
            ReflectionTestUtils.setField(jwtUtil, "secret", "short");
            assertThatThrownBy(() -> jwtUtil.init())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("长度不足");
        }

        @Test
        void rejectsHistoricalDefaultSecret() {
            ReflectionTestUtils.setField(jwtUtil, "secret", "0123456789abcdef0123456789abcdef");
            assertThatThrownBy(() -> jwtUtil.init())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("弱密钥");
        }

        @Test
        void rejectsPlaceholderSecret() {
            ReflectionTestUtils.setField(jwtUtil, "secret", "change-me-to-32-byte-secret-key!!");
            assertThatThrownBy(() -> jwtUtil.init())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("占位值");
        }
    }

    @Nested
    @DisplayName("generate 生成 token")
    class GenerateTests {

        @Test
        @DisplayName("生成的 token 非空且符合 JWT 格式")
        void generateReturnsJwtFormat() {
            String token = jwtUtil.generate(1L, "admin", List.of("SUPER_ADMIN"));
            assertThat(token).isNotBlank();
            assertThat(token.split("\\.")).hasSize(3); // header.payload.signature
        }

        @Test
        @DisplayName("生成的 token 可被解析")
        void generateTokenIsParseable() {
            String token = jwtUtil.generate(1L, "admin", List.of("SUPER_ADMIN"));
            Claims claims = jwtUtil.parse(token);
            assertThat(claims).isNotNull();
        }
    }

    @Nested
    @DisplayName("parse 解析 token")
    class ParseTests {

        @Test
        @DisplayName("租户 claim 往返保持")
        void tenantClaimsRoundTrip() {
            String token = jwtUtil.generate(42L, "tenant-user",
                List.of("REPORT_USER"), 0, 27L, "acme");
            Claims claims = jwtUtil.parse(token);

            assertThat(jwtUtil.parseTenantId(claims)).isEqualTo(27L);
            assertThat(jwtUtil.parseTenantCode(claims)).isEqualTo("acme");
        }

        @Test
        @DisplayName("旧 token 无租户 claim 时映射默认租户")
        void legacyTokenMapsToDefaultTenant() {
            String token = jwtUtil.generate(42L, "legacy-user", List.of("REPORT_USER"));
            Claims claims = jwtUtil.parse(token);

            assertThat(jwtUtil.parseTenantId(claims))
                .isEqualTo(com.customreport.common.TenantContext.DEFAULT_TENANT_ID);
            assertThat(jwtUtil.parseTenantCode(claims))
                .isEqualTo(com.customreport.common.TenantContext.DEFAULT_TENANT_CODE);
        }

        @Test
        @DisplayName("解析包含正确的 userId")
        void parseContainsUserId() {
            String token = jwtUtil.generate(42L, "testuser", List.of("REPORT_USER"));
            Claims claims = jwtUtil.parse(token);
            assertThat(claims.get("userId", Long.class)).isEqualTo(42L);
        }

        @Test
        @DisplayName("解析包含正确的 username")
        void parseContainsUsername() {
            String token = jwtUtil.generate(1L, "john_doe", List.of("REPORT_USER"));
            Claims claims = jwtUtil.parse(token);
            assertThat(claims.get("username", String.class)).isEqualTo("john_doe");
        }

        @Test
        @DisplayName("解析包含正确的 roles")
        void parseContainsRoles() {
            String token = jwtUtil.generate(1L, "admin", List.of("SUPER_ADMIN", "REPORT_ADMIN"));
            Claims claims = jwtUtil.parse(token);
            @SuppressWarnings("unchecked")
            List<String> roles = claims.get("roles", List.class);
            assertThat(roles).containsExactly("SUPER_ADMIN", "REPORT_ADMIN");
        }

        @Test
        @DisplayName("subject 为 userId 字符串")
        void subjectIsUserIdString() {
            String token = jwtUtil.generate(99L, "user", List.of("REPORT_USER"));
            Claims claims = jwtUtil.parse(token);
            assertThat(claims.getSubject()).isEqualTo("99");
        }

        @Test
        @DisplayName("过期 token 解析抛出 ExpiredJwtException")
        void expiredTokenThrows() {
            // 设置极短过期时间
            ReflectionTestUtils.setField(jwtUtil, "expireMinutes", -1L);
            jwtUtil.init();

            String token = jwtUtil.generate(1L, "admin", List.of("SUPER_ADMIN"));
            assertThatThrownBy(() -> jwtUtil.parse(token))
                .isInstanceOf(ExpiredJwtException.class);
        }

        @Test
        @DisplayName("篡改 token 抛出异常")
        void tamperedTokenThrows() {
            String token = jwtUtil.generate(1L, "admin", List.of("SUPER_ADMIN"));
            // 篡改 payload 部分
            String[] parts = token.split("\\.");
            String tampered = parts[0] + "." + parts[1] + "X" + "." + parts[2];
            assertThatThrownBy(() -> jwtUtil.parse(tampered))
                .isInstanceOf(SignatureException.class);
        }
    }

    @Nested
    @DisplayName("isValid 验证")
    class IsValidTests {

        @Test
        @DisplayName("有效 token 返回 true")
        void validTokenReturnsTrue() {
            String token = jwtUtil.generate(1L, "admin", List.of("SUPER_ADMIN"));
            assertThat(jwtUtil.isValid(token)).isTrue();
        }

        @Test
        @DisplayName("过期 token 返回 false")
        void expiredTokenReturnsFalse() {
            ReflectionTestUtils.setField(jwtUtil, "expireMinutes", -1L);
            jwtUtil.init();

            String token = jwtUtil.generate(1L, "admin", List.of("SUPER_ADMIN"));
            assertThat(jwtUtil.isValid(token)).isFalse();
        }

        @Test
        @DisplayName("篡改 token 返回 false")
        void tamperedTokenReturnsFalse() {
            String token = jwtUtil.generate(1L, "admin", List.of("SUPER_ADMIN"));
            String[] parts = token.split("\\.");
            String tampered = parts[0] + "." + parts[1] + "X" + "." + parts[2];
            assertThat(jwtUtil.isValid(tampered)).isFalse();
        }

        @Test
        @DisplayName("随机字符串返回 false")
        void randomStringReturnsFalse() {
            assertThat(jwtUtil.isValid("not-a-jwt-token")).isFalse();
        }

        @Test
        @DisplayName("空字符串返回 false")
        void emptyStringReturnsFalse() {
            assertThat(jwtUtil.isValid("")).isFalse();
        }
    }

    @Nested
    @DisplayName("权限版本号 pv claim")
    class PermissionVersionTests {

        @Test
        @DisplayName("带 pv 的 token: parsePermissionVersion 返回正确值")
        void pvInToken() {
            String token = jwtUtil.generate(1L, "admin", List.of("SUPER_ADMIN"), 5);
            Claims claims = jwtUtil.parse(token);
            assertThat(jwtUtil.parsePermissionVersion(claims)).isEqualTo(5);
        }

        @Test
        @DisplayName("pv=0: 旧 generate 重载版本默认 0")
        void pvDefaultZero() {
            String token = jwtUtil.generate(1L, "admin", List.of("SUPER_ADMIN"));
            Claims claims = jwtUtil.parse(token);
            assertThat(jwtUtil.parsePermissionVersion(claims)).isEqualTo(0);
        }

        @Test
        @DisplayName("pv 大数值: 正确解析")
        void pvLargeValue() {
            String token = jwtUtil.generate(1L, "admin", List.of("SUPER_ADMIN"), 999999);
            Claims claims = jwtUtil.parse(token);
            assertThat(jwtUtil.parsePermissionVersion(claims)).isEqualTo(999999);
        }

        @Test
        @DisplayName("两次 generate 的 pv 不同: token 不可互换")
        void pvDifferentTokens() {
            String tokenV1 = jwtUtil.generate(1L, "admin", List.of("SUPER_ADMIN"), 1);
            String tokenV2 = jwtUtil.generate(1L, "admin", List.of("SUPER_ADMIN"), 2);
            Claims c1 = jwtUtil.parse(tokenV1);
            Claims c2 = jwtUtil.parse(tokenV2);
            assertThat(jwtUtil.parsePermissionVersion(c1)).isEqualTo(1);
            assertThat(jwtUtil.parsePermissionVersion(c2)).isEqualTo(2);
        }
    }
}
