/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.user.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.customreport.module.user.entity.SysUser;
import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

@Mapper
public interface SysUserMapper extends BaseMapper<SysUser> {

    default SysUser selectByUsername(String username) {
        return selectPage(new Page<>(1, 1),
            new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getUsername, username))
            .getRecords().stream().findFirst().orElse(null);
    }

    /** 拥有指定角色编码的所有用户 ID (M7-B 告警收件人用) */
    @Select("SELECT u.id FROM sys_user u " +
            "JOIN sys_user_role ur ON ur.user_id = u.id " +
            "JOIN sys_role r ON r.id = ur.role_id " +
            "WHERE r.code = #{roleCode} AND u.status = 1")
    List<Long> selectIdsByRoleCode(String roleCode);

    /** 查询用户邮箱 (订阅推送用) */
    @Select("SELECT email FROM sys_user WHERE id = #{userId}")
    String selectEmailById(Long userId);

    @Select("SELECT COUNT(*) FROM sys_user WHERE LOWER(username) = LOWER(#{username})")
    long countByUsernameIgnoreCase(@Param("username") String username);

    @Select("""
            <script>
            SELECT COUNT(*) FROM sys_user
            WHERE auth_source = 'SCIM'
              AND identity_provider_id = #{providerId}
              AND scim_external_id = #{externalId}
            <if test="excludedId != null">
              AND id &lt;&gt; #{excludedId}
            </if>
            </script>
            """)
    long countByScimExternalId(@Param("providerId") Long providerId,
                               @Param("externalId") String externalId,
                               @Param("excludedId") Long excludedId);

    @Select("""
            <script>
            SELECT * FROM sys_user
            WHERE auth_source = 'SCIM' AND identity_provider_id = #{providerId}
            <if test="userName != null">
              AND LOWER(username) = LOWER(#{userName})
            </if>
            ORDER BY id
            LIMIT #{limit} OFFSET #{offset}
            </script>
            """)
    List<SysUser> selectScimUsersPage(@Param("providerId") Long providerId,
                                      @Param("userName") String userName,
                                      @Param("offset") long offset,
                                      @Param("limit") long limit);

    @Select("""
            <script>
            SELECT COUNT(*) FROM sys_user
            WHERE auth_source = 'SCIM' AND identity_provider_id = #{providerId}
            <if test="userName != null">
              AND LOWER(username) = LOWER(#{userName})
            </if>
            </script>
            """)
    long countScimUsers(@Param("providerId") Long providerId,
                        @Param("userName") String userName);

    default SysUser selectByEmailIgnoreCase(String email) {
        return selectPage(new Page<>(1, 1),
            new LambdaQueryWrapper<SysUser>()
                .apply("LOWER(email) = LOWER({0})", email)
                .orderByAsc(SysUser::getId))
            .getRecords().stream().findFirst().orElse(null);
    }

    /** Deployment-wide usage for license capacity; intentionally ignores tenant isolation. */
    @InterceptorIgnore(tenantLine = "true")
    @Select("SELECT COUNT(*) FROM sys_user")
    long countAllTenants();

    @Select("SELECT COUNT(*) FROM sys_user")
    long countCurrentTenant();

    @Select("SELECT id FROM sys_user WHERE dept_id = #{deptId}")
    List<Long> selectIdsByDeptId(@Param("deptId") Long deptId);

    @Select("SELECT id FROM sys_user WHERE identity_provider_id = #{providerId} ORDER BY id")
    List<Long> selectIdsByIdentityProviderId(@Param("providerId") Long providerId);

    @Update("UPDATE sys_user SET status = 0, identity_provider_id = NULL, " +
            "scim_external_id = NULL, permission_version = permission_version + 1, " +
            "updated_at = CURRENT_TIMESTAMP WHERE identity_provider_id = #{providerId} " +
            "AND auth_source = 'SCIM'")
    int disableScimUsersByProvider(@Param("providerId") Long providerId);

    /**
     * Authentication must observe user revocation immediately, even when the
     * service update and the next request share a transaction-scoped session.
     */
    @Select("SELECT * FROM sys_user WHERE id = #{id}")
    @Options(flushCache = Options.FlushCachePolicy.TRUE)
    SysUser selectAuthUserById(@Param("id") Long id);

    /**
     * Serialize changes that can remove the last active SUPER_ADMIN. The row is
     * created by V63 and held until the surrounding transaction ends.
     */
    @Select("SELECT lock_key FROM sys_admin_guard_lock " +
            "WHERE lock_key = 'SUPER_ADMIN_LAST_ACTIVE' FOR UPDATE")
    String lockSuperAdminGuard();

    /**
     * Explicit tenant-wide SQL is required here: annotations on service methods
     * are not observed by MyBatis-Plus, so the tenant interceptor must be
     * bypassed at the mapper boundary.
     */
    @InterceptorIgnore(tenantLine = "true")
    @Update("UPDATE sys_user SET permission_version = permission_version + 1 " +
            "WHERE tenant_id = #{tenantId}")
    int incrementPermissionVersionByTenant(@Param("tenantId") Long tenantId);

    @Update("UPDATE sys_user SET permission_version = permission_version + 1 " +
            "WHERE id = #{userId}")
    int incrementPermissionVersionByUserId(@Param("userId") Long userId);

    @InterceptorIgnore(tenantLine = "true")
    @Insert("INSERT INTO sys_admin_guard_lock (lock_key, tenant_id, updated_at) " +
            "VALUES ('SUPER_ADMIN_LAST_ACTIVE', #{tenantId}, CURRENT_TIMESTAMP)")
    int insertAdminGuardLock(@Param("tenantId") Long tenantId);
}
