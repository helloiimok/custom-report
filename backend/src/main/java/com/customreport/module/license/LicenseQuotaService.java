/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.license;

import com.customreport.common.BizException;
import com.customreport.common.contract.DatasourceRuntimeStore;
import com.customreport.module.license.mapper.LicenseQuotaMapper;
import com.customreport.module.user.mapper.SysUserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * Enforces the signed license capacities for resources created at runtime.
 *
 * <p>The caller must already be in the same transaction as the insert. The
 * quota row lock is held until commit, so concurrent application instances
 * cannot both pass the final slot check.
 */
@Service
@RequiredArgsConstructor
public class LicenseQuotaService {

    static final String USERS = "users";
    static final String DATASOURCES = "datasources";

    private final LicenseService licenseService;
    private final LicenseQuotaMapper quotaMapper;
    private final SysUserMapper userMapper;
    private final DatasourceRuntimeStore datasourceStore;

    /**
     * 授权占用快照。统计全部现存资源而不是仅统计启用资源，避免通过
     * “停用旧资源再新建”绕过席位上限，也避免重新启用时突破授权。
     */
    public LicenseUsage usage() {
        long users = userMapper.countAllTenants();
        long datasources = datasourceStore.countAllTenants();
        LicensePayload payload = licenseService.getQuotaPayload();
        boolean licensed = payload != null;
        return new LicenseUsage(
            users,
            licensed ? normalizeLimit(payload.getMaxUsers()) : -1,
            datasources,
            licensed ? normalizeLimit(payload.getMaxDatasources()) : -1
        );
    }

    /**
     * Reserve one user slot. A {@code limit} below zero means unlimited.
     * This method must run in the transaction that inserts the user.
     */
    public void assertCanAddUser() {
        long limit = limit(USERS);
        lockIfLimited(USERS, limit);
        if (limit < 0) return;
        long used = userMapper.countAllTenants();
        rejectIfFull("用户", used, limit);
    }

    /**
     * Reserve one datasource slot. A {@code limit} below zero means unlimited.
     * This method must run in the transaction that inserts the datasource.
     */
    public void assertCanAddDatasource() {
        long limit = limit(DATASOURCES);
        lockIfLimited(DATASOURCES, limit);
        if (limit < 0) return;
        long used = datasourceStore.countAllTenants();
        rejectIfFull("数据源", used, limit);
    }

    public long limit(String quotaKey) {
        LicensePayload payload = licenseService.getQuotaPayload();
        if (payload == null) return -1;
        return switch (quotaKey) {
            case USERS -> normalizeLimit(payload.getMaxUsers());
            case DATASOURCES -> normalizeLimit(payload.getMaxDatasources());
            default -> throw new IllegalArgumentException("未知授权配额: " + quotaKey);
        };
    }

    /** 兼容旧版授权载荷：未声明额度时按不限处理，显式 0 才表示禁止新增。 */
    private static long normalizeLimit(Integer limit) {
        return limit == null ? -1 : limit;
    }

    private void lockIfLimited(String quotaKey, long limit) {
        if (limit >= 0) {
            String locked = quotaMapper.lock(quotaKey);
            if (locked == null) {
                throw new IllegalStateException("授权配额锁缺失: " + quotaKey);
            }
        }
    }

    private static void rejectIfFull(String label, long used, long limit) {
        if (used >= limit) {
            throw new BizException(409,
                label + "数量已达到商业授权上限 " + limit + "，如需扩容请调整授权文件");
        }
    }
}
