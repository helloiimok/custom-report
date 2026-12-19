/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.user.controller;

import com.customreport.common.R;
import com.customreport.module.user.dto.UserVO;
import com.customreport.module.user.service.SysUserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
@Tag(name = "用户管理", description = "用户查询、搜索")
public class UserController {

    private final SysUserService sysUserService;

    @GetMapping("/search")
    @Operation(summary = "搜索用户", description = "按用户名或真实姓名模糊搜索活跃用户，用于 Dashboard 分享选人")
    public R<List<UserVO>> search(@RequestParam String keyword) {
        return R.ok(sysUserService.search(keyword, 20));
    }
}