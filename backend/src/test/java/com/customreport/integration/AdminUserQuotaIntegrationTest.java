/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.integration;

import com.customreport.common.BizException;
import com.customreport.common.TenantContext;
import com.customreport.module.license.LicensePayload;
import com.customreport.module.license.LicenseQuotaService;
import com.customreport.module.license.LicenseService;
import com.customreport.module.user.dto.TemporaryPasswordVO;
import com.customreport.module.user.dto.UserCreateRequest;
import com.customreport.module.user.service.UserAdminService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doReturn;

@DisplayName("P1-07 用户席位许可配额")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class AdminUserQuotaIntegrationTest extends AbstractIntegrationTest {

    private static final String PREFIX = "cr-p1-07-quota-";

    @Autowired private UserAdminService userAdminService;
    @Autowired private LicenseQuotaService quotaService;
    @SpyBean private LicenseService licenseService;

    private long baselineUsers;

    @BeforeEach
    void setUpQuota() {
        cleanTestData();
        baselineUsers = quotaService.usage().usersUsed();
    }

    @AfterEach
    void tearDownQuota() {
        cleanTestData();
    }

    @Test
    @DisplayName("达到用户上限时返回 409 且不留下用户脏数据")
    void shouldRejectAtUserLimitWithoutDirtyData() {
        license((int) baselineUsers);
        String username = uniqueUsername("at-limit");

        assertThatThrownBy(() -> userAdminService.create(request(username)))
            .isInstanceOf(BizException.class)
            .satisfies(e -> assertThat(((BizException) e).getCode()).isEqualTo(409));
        assertThat(userCount(username)).isZero();
    }

    @Test
    @DisplayName("并发创建用户时只成功一个剩余席位")
    void shouldNotOversellUserSeats() throws Exception {
        license((int) baselineUsers + 1);
        int attempts = 4;
        ExecutorService pool = Executors.newFixedThreadPool(attempts);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> futures = new ArrayList<>();
        TenantContext.TenantScope tenant = TenantContext.capture();
        try {
            for (int i = 0; i < attempts; i++) {
                String username = uniqueUsername("concurrent-" + i);
                futures.add(pool.submit((Callable<Boolean>) () -> {
                    start.await(5, TimeUnit.SECONDS);
                    return TenantContext.callWith(tenant, () -> {
                        try {
                            TemporaryPasswordVO created = userAdminService.create(request(username));
                            return created.getUserId() != null;
                        } catch (RuntimeException e) {
                            return false;
                        }
                    });
                }));
            }
            start.countDown();
            long succeeded = 0;
            for (Future<Boolean> future : futures) {
                if (future.get(15, TimeUnit.SECONDS)) succeeded++;
            }
            assertThat(succeeded).isEqualTo(1);
            assertThat(quotaService.usage().usersUsed()).isEqualTo(baselineUsers + 1);
        } finally {
            pool.shutdownNow();
        }
    }

    private UserCreateRequest request(String username) {
        UserCreateRequest req = new UserCreateRequest();
        req.setUsername(username);
        req.setRealName("Quota User");
        req.setDeptId(1L);
        req.setStatus(1);
        req.setRoleIds(List.of());
        return req;
    }

    private void license(int maxUsers) {
        LicensePayload payload = new LicensePayload();
        payload.setMaxUsers(maxUsers);
        payload.setMaxDatasources(-1);
        doReturn(payload).when(licenseService).getQuotaPayload();
        doReturn(true).when(licenseService).isValid();
    }

    private String uniqueUsername(String suffix) {
        return PREFIX + suffix + "-" + UUID.randomUUID().toString().substring(0, 8);
    }

    private long userCount(String username) {
        return jdbcTemplate.queryForObject(
            "SELECT count(*) FROM sys_user WHERE username = ?", Long.class, username);
    }

    private void cleanTestData() {
        jdbcTemplate.update("""
            DELETE FROM sys_user_role WHERE user_id IN
            (SELECT id FROM sys_user WHERE username LIKE ?)
            """, PREFIX + "%");
        jdbcTemplate.update("DELETE FROM audit_log WHERE resource_name LIKE ?", PREFIX + "%");
        jdbcTemplate.update("DELETE FROM sys_user WHERE username LIKE ?", PREFIX + "%");
    }
}
