/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.user.controller;

import com.customreport.common.R;
import com.customreport.module.user.dto.RoleVO;
import com.customreport.module.user.entity.SysRole;
import com.customreport.module.user.mapper.SysRoleMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Comparator;
import java.util.List;

@RestController
@RequestMapping("/api/roles")
@RequiredArgsConstructor
@Tag(name = "角色管理", description = "角色查询")
public class RoleController {

    private final SysRoleMapper sysRoleMapper;

    @GetMapping
    @Operation(summary = "获取所有角色", description = "返回所有系统角色列表，用于 Dashboard 分享选角色")
    public R<List<RoleVO>> list() {
        return R.ok(sysRoleMapper.selectList(null).stream()
            .sorted(Comparator.comparing(SysRole::getId))
            .map(r -> {
                RoleVO vo = new RoleVO();
                vo.setId(r.getId());
                vo.setName(r.getName());
                vo.setCode(r.getCode());
                return vo;
            })
            .toList());
    }
}