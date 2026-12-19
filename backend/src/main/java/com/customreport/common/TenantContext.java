/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.common;

import java.util.Objects;
import java.util.function.Supplier;

/**
 * 当前请求/任务的租户上下文。
 *
 * <p>业务表访问必须在这个上下文中执行。只允许凭据入口（租户编码、app_key、
 * embed token）在 {@link #runAsSystem(Supplier)} 的窄范围内解析所属租户。</p>
 */
public final class TenantContext {

    public static final long DEFAULT_TENANT_ID = 1L;
    public static final String DEFAULT_TENANT_CODE = "default";
    /** 种子数据中保留给部署级管理操作的租户 ID。 */
    public static final long PLATFORM_TENANT_ID = 1L;

    private static final ThreadLocal<TenantScope> CURRENT = new ThreadLocal<>();

    private TenantContext() {
    }

    public static void set(long tenantId, String tenantCode) {
        if (tenantId <= 0) {
            throw new IllegalArgumentException("tenantId must be positive");
        }
        CURRENT.set(new TenantScope(tenantId, normalizeCode(tenantCode)));
    }

    public static TenantScope current() {
        return CURRENT.get();
    }

    public static long requireTenantId() {
        TenantScope scope = CURRENT.get();
        if (scope == null) {
            throw new TenantAccessException("缺少租户上下文，拒绝访问业务数据");
        }
        return scope.tenantId();
    }

    public static TenantScope requireScope() {
        TenantScope scope = CURRENT.get();
        if (scope == null) {
            throw new TenantAccessException("缺少租户上下文，拒绝访问业务数据");
        }
        return scope;
    }

    public static boolean hasTenant() {
        return CURRENT.get() != null;
    }

    /**
     * 在指定租户下执行，可嵌套；退出时恢复外层上下文，最外层退出时清理线程变量。
     */
    public static <T> T runAs(long tenantId, String tenantCode, Supplier<T> action) {
        Objects.requireNonNull(action, "action");
        TenantScope previous = CURRENT.get();
        set(tenantId, tenantCode);
        try {
            return action.get();
        } finally {
            restore(previous);
        }
    }

    public static void runAs(long tenantId, String tenantCode, Runnable action) {
        Objects.requireNonNull(action, "action");
        runAs(tenantId, tenantCode, () -> {
            action.run();
            return null;
        });
    }

    /**
     * 打开租户作用域，供需要跨越受检异常边界的调用方使用。
     * 必须在 try-with-resources 中关闭，以恢复调用前的上下文。
     */
    public static Scope open(long tenantId, String tenantCode) {
        TenantScope previous = CURRENT.get();
        set(tenantId, tenantCode);
        return new Scope(previous);
    }

    /**
     * 仅供凭据解析使用。业务逻辑不得调用；用于先全局查找租户，再立刻 runAs。
     */
    public static <T> T runAsSystem(Supplier<T> action) {
        Objects.requireNonNull(action, "action");
        TenantScope previous = CURRENT.get();
        CURRENT.remove();
        try {
            return action.get();
        } finally {
            restore(previous);
        }
    }

    public static TenantScope capture() {
        return CURRENT.get();
    }

    public static <T> T callWith(TenantScope scope, Supplier<T> action) {
        Objects.requireNonNull(action, "action");
        if (scope == null) {
            return runAsSystem(action);
        }
        return runAs(scope.tenantId(), scope.tenantCode(), action);
    }

    public static void clear() {
        CURRENT.remove();
    }

    private static void restore(TenantScope previous) {
        if (previous == null) {
            CURRENT.remove();
        } else {
            CURRENT.set(previous);
        }
    }

    private static String normalizeCode(String code) {
        return code == null || code.isBlank() ? DEFAULT_TENANT_CODE : code.trim();
    }

    public static final class Scope implements AutoCloseable {
        private final TenantScope previous;
        private boolean closed;

        private Scope(TenantScope previous) {
            this.previous = previous;
        }

        @Override
        public void close() {
            if (!closed) {
                restore(previous);
                closed = true;
            }
        }
    }

    public record TenantScope(long tenantId, String tenantCode) {
        public TenantScope {
            if (tenantId <= 0) {
                throw new IllegalArgumentException("tenantId must be positive");
            }
            tenantCode = normalizeCode(tenantCode);
        }

        public static TenantScope defaultTenant() {
            return new TenantScope(DEFAULT_TENANT_ID, DEFAULT_TENANT_CODE);
        }
    }
}
