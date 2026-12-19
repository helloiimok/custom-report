/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.user.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.customreport.module.user.entity.SysDepartment;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface SysDepartmentMapper extends BaseMapper<SysDepartment> {

    @Select("<script>SELECT dept_id, COUNT(*) AS user_count FROM sys_user " +
            "WHERE dept_id IN " +
            "<foreach item='id' collection='deptIds' open='(' separator=',' close=')'>#{id}</foreach> " +
            "GROUP BY dept_id</script>")
    List<DepartmentUserCount> countUsersByDeptIds(@Param("deptIds") List<Long> deptIds);

    class DepartmentUserCount {
        private Long deptId;
        private Long userCount;

        public Long getDeptId() {
            return deptId;
        }

        public void setDeptId(Long deptId) {
            this.deptId = deptId;
        }

        public Long getUserCount() {
            return userCount;
        }

        public void setUserCount(Long userCount) {
            this.userCount = userCount;
        }
    }
}
