/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.integration;

import com.customreport.common.BizException;
import com.customreport.module.user.dto.DepartmentRequest;
import com.customreport.module.user.dto.RoleAssignmentRequest;
import com.customreport.module.user.dto.RoleRequest;
import com.customreport.module.user.dto.TemporaryPasswordVO;
import com.customreport.module.user.dto.UserUpdateRequest;
import com.customreport.module.user.dto.UserCreateRequest;
import com.customreport.module.user.entity.SysUser;
import com.customreport.module.user.mapper.SysUserMapper;
import com.customreport.module.user.service.DepartmentAdminService;
import com.customreport.module.user.service.RoleAdminService;
import com.customreport.module.user.service.UserAdminService;
import com.customreport.security.JwtUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DisplayName("P1-07 用户角色部门商业化能力")
class AdminUserRoleDepartmentIntegrationTest extends AbstractIntegrationTest {

    private static final String TEMP_PASSWORD_PATTERN =
        "^(?=.*[A-Z])(?=.*[a-z])(?=.*\\d)(?=.*[!@#$%*\\-_=+]).{16}$";

    @Autowired private UserAdminService userAdminService;
    @Autowired private RoleAdminService roleAdminService;
    @Autowired private DepartmentAdminService departmentAdminService;
    @Autowired private SysUserMapper userMapper;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtUtil jwtUtil;
    @Autowired private ObjectMapper objectMapper;

    @Test
    @DisplayName("创建用户返回一次性临时密码，数据库只保存 BCrypt 哈希")
    void shouldCreateUserWithOneTimeTemporaryPassword() throws Exception {
        String username = uniqueUsername("create");
        MvcResult result = mockMvc.perform(post("/api/admin/users")
                .with(authentication(adminAuthentication()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request(username, 1L, 1))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(0))
            .andReturn();
        JsonNode data = json(result).path("data");
        Long userId = data.path("userId").asLong();
        String temporaryPassword = data.path("temporaryPassword").asText();

        assertThat(userId).isPositive();
        assertThat(temporaryPassword).matches(TEMP_PASSWORD_PATTERN);
        SysUser stored = userMapper.selectById(userId);
        assertThat(stored.getPasswordHash()).isNotEqualTo(temporaryPassword);
        assertThat(stored.getPasswordHash()).startsWith("$2");
        assertThat(passwordEncoder.matches(temporaryPassword, stored.getPasswordHash()))
            .isTrue();
        assertThat(stored.getPasswordChangeRequired()).isTrue();
        assertThat(adminAuditText(stored.getId())).doesNotContain(
            temporaryPassword, stored.getPasswordHash(), "\"password\"");
        assertThat(adminAuditText(stored.getId())).contains(username, "USER_CREATE");
    }

    @Test
    @DisplayName("首次登录只允许查看本人信息与修改密码")
    void shouldRestrictFirstLoginUntilPasswordChanged() throws Exception {
        TemporaryPasswordVO created = userAdminService.create(
            request(uniqueUsername("first-login"), 1L, 1));

        MvcResult login = mockMvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "tenantCode", "default",
                    "username", userMapper.selectById(created.getUserId()).getUsername(),
                    "password", created.getTemporaryPassword()))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.mustChangePassword").value(true))
            .andReturn();
        String token = json(login).path("data").path("token").asText();

        mockMvc.perform(get("/api/auth/me").header("Authorization", bearer(token)))
            .andExpect(status().isOk());
        mockMvc.perform(get("/api/admin/users").header("Authorization", bearer(token)))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value(403));
    }

    @Test
    @DisplayName("状态、角色与密码重置会使旧 JWT 返回 401")
    void shouldInvalidateTokenAfterSecurityChanges() throws Exception {
        TemporaryPasswordVO created = userAdminService.create(
            request(uniqueUsername("token-state"), 1L, 1));
        String token = tokenFor(created.getUserId());

        userAdminService.updateStatus(created.getUserId(), 0);
        assertUnauthorized(token);

        userAdminService.updateStatus(created.getUserId(), 1);
        token = tokenFor(created.getUserId());
        RoleAssignmentRequest roles = new RoleAssignmentRequest();
        roles.setRoleIds(List.of());
        userAdminService.assignRoles(created.getUserId(), roles.getRoleIds());
        assertUnauthorized(token);

        token = tokenFor(created.getUserId());
        userAdminService.resetPassword(created.getUserId());
        assertUnauthorized(token);
    }

    @Test
    @DisplayName("更新用户资料、重置密码与角色删除均留下可核验审计")
    void shouldAuditProfileResetAndRoleDeletion() throws Exception {
        String username = uniqueUsername("audit");
        MvcResult created = mockMvc.perform(post("/api/admin/users")
                .with(authentication(adminAuthentication()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request(username, 1L, 1))))
            .andExpect(status().isOk())
            .andReturn();
        Long userId = json(created).path("data").path("userId").asLong();
        UserUpdateRequest update = new UserUpdateRequest();
        update.setRealName("Updated Audit User");
        update.setEmail("updated-audit@example.test");
        update.setPhone("13800000000");
        update.setDeptId(1L);

        mockMvc.perform(put("/api/admin/users/{id}", userId)
                .with(authentication(adminAuthentication()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(update)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(0));
        assertThat(adminAuditText(userId)).contains("USER_UPDATE", "Updated Audit User");

        MvcResult reset = mockMvc.perform(post(
                "/api/admin/users/{id}/password-reset", userId)
                .with(authentication(adminAuthentication())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.temporaryPassword").isString())
            .andReturn();
        String resetPassword = json(reset).path("data").path("temporaryPassword").asText();
        assertThat(resetPassword).matches(TEMP_PASSWORD_PATTERN);
        assertThat(adminAuditText(userId))
            .contains("USER_PASSWORD_RESET")
            .doesNotContain(resetPassword, "\"password\"", "$2");

        RoleRequest roleReq = new RoleRequest();
        roleReq.setCode(uniqueCode());
        roleReq.setName("Audit Delete Role");
        MvcResult roleCreated = mockMvc.perform(post("/api/admin/roles")
                .with(authentication(adminAuthentication()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(roleReq)))
            .andExpect(status().isOk())
            .andReturn();
        Long roleId = json(roleCreated).path("data").asLong();
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .delete("/api/admin/roles/{id}", roleId)
                .with(authentication(adminAuthentication())))
            .andExpect(status().isOk());
        Long auditCount = jdbcTemplate.queryForObject("""
            SELECT COUNT(*) FROM audit_log
            WHERE action = 'ROLE_DELETE' AND resource_id = ?
            """, Long.class, roleId);
        assertThat(auditCount).isEqualTo(1L);
    }

    @Test
    @DisplayName("仍有下级部门或用户引用的部门拒绝删除")
    void shouldProtectDepartmentReferences() {
        DepartmentRequest parentReq = new DepartmentRequest();
        parentReq.setParentId(0L);
        parentReq.setName(uniqueName("protected-parent"));
        Long parentId = departmentAdminService.create(parentReq);

        DepartmentRequest childReq = new DepartmentRequest();
        childReq.setParentId(parentId);
        childReq.setName(uniqueName("protected-child"));
        Long childId = departmentAdminService.create(childReq);
        assertConflict(() -> departmentAdminService.delete(parentId));

        userAdminService.create(request(uniqueUsername("dept-protected"), childId, 1));
        assertConflict(() -> departmentAdminService.delete(childId));
    }

    @Test
    @DisplayName("删除自定义角色会清理用户关联并使其旧令牌失效")
    void shouldCleanRoleAssociationsAndInvalidateUsers() throws Exception {
        RoleRequest roleReq = new RoleRequest();
        roleReq.setCode(uniqueCode());
        roleReq.setName("Deletion Cleanup Role");
        Long roleId = roleAdminService.create(roleReq);
        TemporaryPasswordVO created = userAdminService.create(
            request(uniqueUsername("role-delete"), 1L, 1));
        userAdminService.assignRoles(created.getUserId(), List.of(roleId));
        String token = tokenFor(created.getUserId());

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .delete("/api/admin/roles/{id}", roleId)
                .with(authentication(adminAuthentication())))
            .andExpect(status().isOk());

        assertUnauthorized(token);
        Long left = jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM sys_user_role WHERE role_id = ?", Long.class, roleId);
        assertThat(left).isZero();
        assertConflict(() -> roleAdminService.delete(1L));
    }

    @Test
    @DisplayName("最后启用的超级管理员不能被禁用或移除角色")
    void shouldProtectLastActiveSuperAdmin() {
        assertThatThrownBy(() -> userAdminService.updateStatus(1L, 0))
            .isInstanceOf(BizException.class)
            .satisfies(e -> assertThat(((BizException) e).getCode()).isEqualTo(409));
        assertThatThrownBy(() -> userAdminService.assignRoles(1L, List.of()))
            .isInstanceOf(BizException.class)
            .satisfies(e -> assertThat(((BizException) e).getCode()).isEqualTo(409));
    }

    @Test
    @DisplayName("部门环路以 409 拒绝，移动部门会使直属用户旧令牌失效")
    void shouldRejectDepartmentCycleAndInvalidateMovedUsers() throws Exception {
        DepartmentRequest parentReq = new DepartmentRequest();
        parentReq.setParentId(0L);
        parentReq.setName(uniqueName("parent"));
        Long parentId = departmentAdminService.create(parentReq);

        DepartmentRequest childReq = new DepartmentRequest();
        childReq.setParentId(parentId);
        childReq.setName(uniqueName("child"));
        Long childId = departmentAdminService.create(childReq);

        DepartmentRequest cycle = new DepartmentRequest();
        cycle.setParentId(childId);
        cycle.setName(parentReq.getName());
        assertThatThrownBy(() -> departmentAdminService.update(parentId, cycle))
            .isInstanceOf(BizException.class)
            .satisfies(e -> assertThat(((BizException) e).getCode()).isEqualTo(409));

        TemporaryPasswordVO user = userAdminService.create(
            request(uniqueUsername("dept-move"), childId, 1));
        String token = tokenFor(user.getUserId());

        DepartmentRequest moved = new DepartmentRequest();
        moved.setParentId(0L);
        moved.setName(childReq.getName());
        departmentAdminService.update(childId, moved);

        assertUnauthorized(token);
    }

    @Test
    @DisplayName("角色编码变更与用户名大小写冲突产生正确审计与 409")
    void shouldInvalidateRoleUsersAndRejectCaseInsensitiveDuplicate() {
        RoleRequest roleReq = new RoleRequest();
        roleReq.setCode(uniqueCode());
        roleReq.setName("Case Role");
        Long roleId = roleAdminService.create(roleReq);
        TemporaryPasswordVO user = userAdminService.create(
            request(uniqueUsername("role-code"), 1L, 1));
        userAdminService.assignRoles(user.getUserId(), List.of(roleId));
        int before = userMapper.selectById(user.getUserId()).getPermissionVersion();

        RoleRequest changed = new RoleRequest();
        changed.setCode(roleReq.getCode() + "_X");
        changed.setName(roleReq.getName());
        roleAdminService.update(roleId, changed);
        assertThat(userMapper.selectById(user.getUserId()).getPermissionVersion()).isGreaterThan(before);

        String existing = userMapper.selectById(user.getUserId()).getUsername();
        assertThatThrownBy(() -> userAdminService.create(request(existing.toUpperCase(), 1L, 1)))
            .isInstanceOf(BizException.class)
            .satisfies(e -> assertThat(((BizException) e).getCode()).isEqualTo(409));
    }

    @Test
    @DisplayName("用户被删除后 JWT 返回 401")
    void shouldRejectTokenForDeletedOrDisabledUser() throws Exception {
        TemporaryPasswordVO created = userAdminService.create(
            request(uniqueUsername("jwt-deleted"), 1L, 1));
        String token = tokenFor(created.getUserId());
        jdbcTemplate.update("DELETE FROM sys_user_role WHERE user_id = ?", created.getUserId());
        jdbcTemplate.update("DELETE FROM sys_user WHERE id = ?", created.getUserId());

        mockMvc.perform(get("/api/auth/me").header("Authorization", bearer(token)))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code").value(401));
    }

    private UserCreateRequest request(String username, Long deptId, int status) {
        UserCreateRequest req = new UserCreateRequest();
        req.setUsername(username);
        req.setRealName("Test User");
        req.setDeptId(deptId);
        req.setStatus(status);
        req.setRoleIds(List.of());
        return req;
    }

    private String tokenFor(Long userId) {
        SysUser user = userMapper.selectById(userId);
        return jwtUtil.generate(user.getId(), user.getUsername(), List.of("USER"),
            user.getPermissionVersion() == null ? 0 : user.getPermissionVersion());
    }

    private void assertUnauthorized(String token) throws Exception {
        mockMvc.perform(get("/api/auth/me").header("Authorization", bearer(token)))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code").value(401));
    }

    private void assertConflict(org.assertj.core.api.ThrowableAssert.ThrowingCallable action) {
        assertThatThrownBy(action)
            .isInstanceOf(BizException.class)
            .satisfies(e -> assertThat(((BizException) e).getCode()).isEqualTo(409));
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }

    private org.springframework.security.core.Authentication adminAuthentication() {
        com.customreport.security.LoginUser admin = new com.customreport.security.LoginUser();
        admin.setUserId(1L);
        admin.setUsername("admin");
        admin.setRoles(List.of("SUPER_ADMIN"));
        admin.setEnabled(true);
        return new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
            admin, null, admin.getAuthorities());
    }

    private JsonNode json(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private String adminAuditText(Long userId) {
        return jdbcTemplate.queryForObject("""
            SELECT COALESCE(string_agg(
                action || ' ' || COALESCE(request_payload::text, '') || ' '
                    || COALESCE(error_message, ''),
                ' '), '')
            FROM audit_log WHERE resource_type = 'sys_user' AND resource_id = ?
            """, String.class, userId);
    }

    private String uniqueUsername(String prefix) {
        return "cr-p1-07-" + prefix + "-" + UUID.randomUUID().toString().substring(0, 8);
    }

    private String uniqueName(String prefix) {
        return "CR-P1-07 " + prefix + " " + UUID.randomUUID().toString().substring(0, 8);
    }

    private String uniqueCode() {
        return "CR_P1_07_" + UUID.randomUUID().toString().replace("-", "").substring(0, 10).toUpperCase();
    }
}
