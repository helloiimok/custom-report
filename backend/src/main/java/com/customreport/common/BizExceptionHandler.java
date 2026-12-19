/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.common;

import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;

import java.util.Map;

import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@Slf4j
@RestControllerAdvice
public class BizExceptionHandler {

    @ExceptionHandler(BizException.class)
    public ResponseEntity<R<Map<String, Object>>> handleBiz(BizException e) {
        log.warn("业务异常：{}", e.getMessage());
        int http = switch (e.getCode()) {
            case 400, 401, 403, 404, 409 -> e.getCode();
            default -> 500;
        };
        Map<String, Object> data = null;
        if (e.getDetails() != null && !e.getDetails().isEmpty()) {
            data = new java.util.HashMap<>(e.getDetails());
        }
        return ResponseEntity.status(http).body(R.fail(e.getCode(), e.getMessage(), data));
    }

    // ===== 参数校验 =====

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<R<Void>> handleValidation(MethodArgumentNotValidException e) {
        String msg = e.getBindingResult().getFieldErrors().stream()
                .findFirst()
                .map(fe -> fe.getField() + ": " + fe.getDefaultMessage())
                .orElse("参数校验失败");
        return ResponseEntity.status(400).body(R.fail(400, msg));
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<R<Void>> handleMissingParam(MissingServletRequestParameterException e) {
        log.warn("缺少必填参数: {}", e.getMessage());
        return ResponseEntity.status(400).body(R.fail(400, "缺少必填参数: " + e.getParameterName()));
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<R<Void>> handleTypeMismatch(MethodArgumentTypeMismatchException e) {
        log.warn("参数类型错误: {}", e.getMessage());
        return ResponseEntity.status(400).body(R.fail(400, "参数 " + e.getName() + " 类型不匹配"));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<R<Void>> handleNotReadable(HttpMessageNotReadableException e) {
        log.warn("请求体解析失败: {}", e.getMessage());
        return ResponseEntity.status(400).body(R.fail(400, "请求参数格式错误，请检查 JSON 格式"));
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<R<Void>> handleConstraintViolation(ConstraintViolationException e) {
        String msg = e.getConstraintViolations().stream()
                .findFirst()
                .map(cv -> cv.getPropertyPath() + ": " + cv.getMessage())
                .orElse("参数校验失败");
        log.warn("参数约束校验失败: {}", msg);
        return ResponseEntity.status(400).body(R.fail(400, msg));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<R<Void>> handleIllegalArg(IllegalArgumentException e) {
        log.warn("参数不合法: {}", e.getMessage());
        return ResponseEntity.status(400).body(R.fail(400, "参数不合法: " + e.getMessage()));
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<R<Void>> handleMethodNotSupported(HttpRequestMethodNotSupportedException e) {
        log.warn("请求方法不支持: {}", e.getMessage());
        return ResponseEntity.status(405).body(R.fail(405, "请求方法不支持: " + e.getMethod()));
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<R<Void>> handleMediaTypeNotSupported(HttpMediaTypeNotSupportedException e) {
        log.warn("媒体类型不支持: {}", e.getMessage());
        return ResponseEntity.status(415).body(R.fail(415, "不支持的媒体类型: " + e.getContentType()));
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<R<Void>> handleUploadTooLarge(MaxUploadSizeExceededException e) {
        long maxBytes = e.getMaxUploadSize();
        String maxDesc = maxBytes >= 1024 * 1024
                ? (maxBytes / 1024 / 1024) + "MB"
                : (maxBytes / 1024) + "KB";
        log.warn("上传文件超限: {}", e.getMessage());
        return ResponseEntity.status(413).body(R.fail(413, "上传文件过大，最大允许 " + maxDesc));
    }

    // ===== 安全 =====

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<R<Void>> handleAuth(AuthenticationException e) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(R.fail(401, "未登录或登录已过期"));
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<R<Void>> handleDenied(AccessDeniedException e) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(R.fail(403, "无权限访问"));
    }

    @ExceptionHandler(TenantAccessException.class)
    public ResponseEntity<R<Void>> handleTenantAccess(TenantAccessException e) {
        log.warn("租户访问被拒绝：{}", e.getMessage());
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(R.fail(403, "无权访问该租户数据"));
    }

    // ===== 兜底 =====

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<R<Void>> handleNotFound(NoResourceFoundException e) {
        log.warn("资源不存在: {}", e.getMessage());
        return ResponseEntity.status(404).body(R.fail(404, "请求的资源不存在"));
    }

    @ExceptionHandler(NullPointerException.class)
    public ResponseEntity<R<Void>> handleNpe(NullPointerException e) {
        log.error("空指针异常", e);
        return ResponseEntity.status(500).body(R.fail(500, "服务异常：数据为空，请联系管理员"));
    }

    @ExceptionHandler(DataAccessException.class)
    public ResponseEntity<R<Void>> handleDataAccess(DataAccessException e) {
        log.error("数据库访问异常", e);
        return ResponseEntity.status(500).body(R.fail(500, "数据库访问异常，请稍后重试"));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<R<Void>> handleOther(Exception e) {
        log.error("未捕获异常", e);
        // 不对外暴露异常详情，防止泄露内部实现信息
        return ResponseEntity.status(500).body(R.fail(500, "服务器内部错误，请联系管理员"));
    }
}
