/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.auth;

import com.customreport.common.BizException;
import com.customreport.common.R;
import com.customreport.module.auth.dto.LoginRequest;
import com.customreport.module.auth.dto.LoginOptionsResponse;
import com.customreport.module.auth.dto.LoginResponse;
import com.customreport.module.auth.dto.LogoutResponse;
import com.customreport.infra.web.ClientIpResolver;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
@Tag(name = "认证管理", description = "账号登录、OIDC 联邦登录与当前用户信息")
public class AuthController {

    private final AuthService authService;
    private final ClientIpResolver ipResolver;

    @GetMapping("/login-options")
    @Operation(summary = "获取登录选项", description = "返回当前部署的租户模式和登录交互要求")
    public R<LoginOptionsResponse> loginOptions() {
        return R.ok(authService.loginOptions());
    }

    @PostMapping("/login")
    @Operation(summary = "用户登录", description = "用户名密码登录，返回 JWT Token")
    public R<LoginResponse> login(@Valid @RequestBody LoginRequest req, HttpServletRequest request) {
        String ip = ipResolver.resolve(request);
        return R.ok(authService.login(req, ip));
    }

    @GetMapping("/me")
    @Operation(summary = "获取当前用户信息", description = "根据 JWT Token 获取当前登录用户信息和角色")
    public R<LoginResponse> me() {
        return R.ok(authService.me());
    }

    @PostMapping("/change-password")
    @Operation(summary = "修改密码")
    public R<Void> changePassword(@RequestBody Map<String, String> body) {
        String oldPassword = body.get("oldPassword");
        String newPassword = body.get("newPassword");
        if (oldPassword == null || newPassword == null) throw new BizException(400, "参数不能为空");
        authService.changePassword(oldPassword, newPassword);
        return R.ok();
    }

    @PostMapping("/logout")
    @Operation(summary = "退出登录", description = "撤销当前用户全部平台会话，并返回可选的 OIDC 退出地址")
    public R<LogoutResponse> logout() {
        return R.ok(authService.logout());
    }

}
