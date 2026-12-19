/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.infra.audit;

import com.customreport.common.BizException;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;

import static org.assertj.core.api.Assertions.assertThat;

class AdminAuditServiceTest {

    private static final String SECRET =
        "jdbc:postgresql://db.internal:5432/report?user=secret-user&password=secret-password";

    @Test
    void errorSummaryDoesNotPersistExceptionMessages() {
        assertThat(AdminAuditService.errorSummary(
            new BizException(409, "duplicate " + SECRET)))
            .isEqualTo("业务异常[code=409]");
        assertThat(AdminAuditService.errorSummary(
            new DataAccessResourceFailureException(SECRET)))
            .isEqualTo("数据访问异常");
        assertThat(AdminAuditService.errorSummary(
            new IllegalArgumentException(SECRET)))
            .isEqualTo("参数异常");
        assertThat(AdminAuditService.errorSummary(
            new IllegalStateException(SECRET)))
            .isEqualTo("操作失败[IllegalStateException]");
        assertThat(AdminAuditService.errorSummary(null))
            .isEqualTo("操作失败[未知异常]");
    }

    @Test
    void allErrorSummariesExcludeSensitiveDetails() {
        for (Throwable error : new Throwable[]{
            new BizException(SECRET),
            new DataAccessResourceFailureException(SECRET),
            new IllegalArgumentException(SECRET),
            new IllegalStateException(SECRET),
            null
        }) {
            assertThat(AdminAuditService.errorSummary(error))
                .doesNotContain(SECRET)
                .doesNotContain("secret-user")
                .doesNotContain("secret-password")
                .doesNotContain("db.internal");
        }
    }
}
