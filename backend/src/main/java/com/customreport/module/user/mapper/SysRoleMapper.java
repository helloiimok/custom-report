/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.user.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.customreport.module.user.entity.SysRole;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface SysRoleMapper extends BaseMapper<SysRole> {

    @Select("<script>SELECT role_id, COUNT(*) AS user_count FROM sys_user_role " +
            "WHERE role_id IN " +
            "<foreach item='id' collection='roleIds' open='(' separator=',' close=')'>#{id}</foreach> " +
            "GROUP BY role_id</script>")
    List<RoleUserCount> countUsersByRoleIds(@Param("roleIds") List<Long> roleIds);

    @Delete("DELETE FROM sys_user_role WHERE role_id = #{roleId}")
    int deleteUserRoles(@Param("roleId") Long roleId);

    @Delete("DELETE FROM sys_role_report WHERE role_id = #{roleId}")
    int deleteReportGrants(@Param("roleId") Long roleId);

    @Delete("DELETE FROM sys_role_category WHERE role_id = #{roleId}")
    int deleteCategoryGrants(@Param("roleId") Long roleId);

    @Delete("DELETE FROM report_dataset_permission WHERE role_id = #{roleId}")
    int deleteDatasetPermissions(@Param("roleId") Long roleId);

    @Delete("DELETE FROM report_data_scope_rule WHERE role_id = #{roleId}")
    int deleteDataScopeRules(@Param("roleId") Long roleId);

    @Delete("DELETE FROM dashboard_share WHERE share_type = 'role' AND share_to_id = #{roleId}")
    int deleteDashboardShares(@Param("roleId") Long roleId);

    class RoleUserCount {
        private Long roleId;
        private Long userCount;

        public Long getRoleId() {
            return roleId;
        }

        public void setRoleId(Long roleId) {
            this.roleId = roleId;
        }

        public Long getUserCount() {
            return userCount;
        }

        public void setUserCount(Long userCount) {
            this.userCount = userCount;
        }
    }
}
