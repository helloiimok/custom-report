/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.integration;

import com.customreport.common.BizException;
import com.customreport.common.contract.ManualUserRoleAssignments;
import com.customreport.module.community.CommunityManualUserRoleAssignments;
import com.customreport.module.community.CommunitySchemaBoundary;
import com.customreport.module.user.dto.UserCreateRequest;
import com.customreport.module.user.mapper.SysUserMapper;
import com.customreport.module.user.service.UserAdminService;
import com.customreport.module.user.service.UserAuthorizationService;
import com.customreport.security.JwtUtil;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Import(CommunityManualUserRoleAssignmentsIntegrationTest.RoleWiring.class)
class CommunityManualUserRoleAssignmentsIntegrationTest extends AbstractIntegrationTest {
    @Autowired private UserAdminService users;
    @Autowired private SysUserMapper userMapper;
    @Autowired private JwtUtil jwt;
    @Autowired private PlatformTransactionManager transactions;
    @Autowired private UserAuthorizationService authorization;

    @Test
    void ordinaryBuildDoesNotRegisterCommunityRoleAssignments() {
        candidateContext(false).run(context -> assertThat(context).doesNotHaveBean(ManualUserRoleAssignments.class));
    }

    @Test
    void communityChannelRefusesDatabaseWithIdentityRoleSources() {
        candidateContext(true).run(context -> assertThat(context.getStartupFailure())
                .hasRootCauseInstanceOf(IllegalStateException.class)
                .hasStackTraceContaining("sys_identity_managed_role"));
    }

    @Test
    void communityChannelWiresRolesWhenIdentityRoleStorageIsAbsent() {
        removeIdentityRoleStorage();
        long userId = users.create(request("community-channel-role", List.of())).getUserId();
        long roleId = createRole("community-channel-role");
        candidateContext(true).run(context -> {
            assertThat(context).hasSingleBean(ManualUserRoleAssignments.class);
            var assignments = context.getBean(ManualUserRoleAssignments.class);
            assertThat(assignments.replaceManualRoles(userId, List.of(roleId))).isTrue();
            assertThat(roleIds(userId)).containsExactly(roleId);
            assertThat(userMapper.selectById(userId).getPermissionVersion()).isEqualTo(2);
        });
    }

    private ApplicationContextRunner candidateContext(boolean community) {
        var runner = new ApplicationContextRunner()
                .withBean(UserAuthorizationService.class, () -> authorization)
                .withBean(org.springframework.jdbc.core.JdbcTemplate.class, () -> jdbcTemplate)
                .withUserConfiguration(CommunitySchemaBoundary.class,
                        CommunityManualUserRoleAssignments.ChannelConfiguration.class);
        if (community) {
            runner = runner.withInitializer(context -> context.addProtocolResolver((path, loader) ->
                    path.equals("classpath:META-INF/customreport/community-channel")
                            ? new ByteArrayResource(new byte[0]) : null));
        }
        return runner;
    }

    @Test
    void createsUserAndAssignsDeduplicatedLocalRolesWithoutIdentityStorage() {
        removeIdentityRoleStorage();
        long roleId = createRole("community-local");
        long userId = users.create(request("community-local", List.of(roleId, roleId))).getUserId();

        assertThat(roleIds(userId)).containsExactly(roleId);
        assertThat(userMapper.selectById(userId).getPermissionVersion()).isEqualTo(1);
        users.assignRoles(userId, null);
        assertThat(roleIds(userId)).isEmpty();
        assertThat(userMapper.selectById(userId).getPermissionVersion()).isEqualTo(2);
    }

    @Test
    void actualRoleEndpointInvalidatesJwtForChangedAndUnchangedRoles() throws Exception {
        removeIdentityRoleStorage();
        long userId = users.create(request("community-session", List.of())).getUserId();
        jdbcTemplate.update("UPDATE sys_user SET password_change_required = FALSE WHERE id = ?", userId);
        long roleId = createRole("community-session");

        for (int attempt = 0; attempt < 2; attempt++) {
            var user = userMapper.selectById(userId);
            String token = jwt.generate(userId, user.getUsername(), authorization.roleCodes(userId),
                    user.getPermissionVersion());
            mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk());
            mockMvc.perform(put("/api/admin/users/{id}/roles", userId)
                            .with(authentication(mockSuperAdminAuthentication()))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"roleIds\":[" + roleId + "," + roleId + "]}"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(0));
            assertThat(roleIds(userId)).containsExactly(roleId);
            assertThat(userMapper.selectById(userId).getPermissionVersion())
                    .isEqualTo(user.getPermissionVersion() + 1);
            mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                    .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value(401));
        }
    }

    @Test
    void preservesLastActiveSuperAdminAndPermissionVersion() {
        removeIdentityRoleStorage();
        int version = userMapper.selectById(1L).getPermissionVersion();
        assertThatThrownBy(() -> nested(() -> users.assignRoles(1L, List.of())))
                .isInstanceOfSatisfying(BizException.class, error -> assertThat(error.getCode()).isEqualTo(409));
        assertThat(authorization.roleCodes(1L)).contains("SUPER_ADMIN");
        assertThat(userMapper.selectById(1L).getPermissionVersion()).isEqualTo(version);
    }

    @Test
    void rollsBackDeletedRolesAndSessionVersionWhenReplacementInsertFails() {
        removeIdentityRoleStorage();
        long original = createRole("community-before-failure");
        long rejected = createRole("community-rejected");
        long userId = users.create(request("community-replace-rollback", List.of(original))).getUserId();
        int version = userMapper.selectById(userId).getPermissionVersion();
        rejectRoleInsert(rejected);

        assertThatThrownBy(() -> nested(() -> users.assignRoles(userId, List.of(rejected))))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(roleIds(userId)).containsExactly(original);
        assertThat(userMapper.selectById(userId).getPermissionVersion()).isEqualTo(version);
    }

    @Test
    void rollsBackNewUserWhenLocalRoleWriteFails() {
        removeIdentityRoleStorage();
        long rejected = createRole("community-create-rejected");
        rejectRoleInsert(rejected);
        assertThatThrownBy(() -> nested(() -> users.create(request("community-create-rollback", List.of(rejected)))))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT count(*) FROM sys_user WHERE username = 'community-create-rollback'", Long.class)).isZero();
    }

    @Test
    void rejectsUnknownRolesBeforeChangingRolesOrSessionVersion() {
        removeIdentityRoleStorage();
        long original = createRole("community-valid");
        long userId = users.create(request("community-invalid-role", List.of(original))).getUserId();
        int version = userMapper.selectById(userId).getPermissionVersion();
        assertThatThrownBy(() -> nested(() -> users.assignRoles(userId, List.of(Long.MAX_VALUE))))
                .isInstanceOfSatisfying(BizException.class, error -> assertThat(error.getCode()).isEqualTo(400));
        assertThat(roleIds(userId)).containsExactly(original);
        assertThat(userMapper.selectById(userId).getPermissionVersion()).isEqualTo(version);
    }

    private void nested(Runnable action) {
        var transaction = new TransactionTemplate(transactions);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_NESTED);
        transaction.executeWithoutResult(status -> action.run());
    }

    private void rejectRoleInsert(long roleId) {
        jdbcTemplate.execute("ALTER TABLE sys_user_role ADD CONSTRAINT community_role_insert_failure CHECK (role_id <> " + roleId + ")");
    }

    private long createRole(String code) {
        return jdbcTemplate.queryForObject("INSERT INTO sys_role (code, name) VALUES (?, ?) RETURNING id",
                Long.class, code, code);
    }

    private List<Long> roleIds(long userId) {
        return jdbcTemplate.queryForList("SELECT role_id FROM sys_user_role WHERE user_id = ? ORDER BY role_id",
                Long.class, userId);
    }

    private void removeIdentityRoleStorage() {
        jdbcTemplate.execute("DROP TABLE sys_identity_managed_role");
    }

    private UserCreateRequest request(String username, List<Long> roles) {
        var request = new UserCreateRequest();
        request.setUsername(username);
        request.setRealName("社区角色测试");
        request.setStatus(1);
        request.setDeptId(1L);
        request.setRoleIds(roles);
        return request;
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class RoleWiring {
        @Bean
        @Primary
        ManualUserRoleAssignments communityRolesForIntegrationTest(UserAuthorizationService authorization) {
            return new CommunityManualUserRoleAssignments(authorization);
        }
    }
}
