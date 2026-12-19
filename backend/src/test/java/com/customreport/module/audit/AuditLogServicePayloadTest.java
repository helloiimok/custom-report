/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.audit;

import org.junit.jupiter.api.Test;

import javax.sql.rowset.serial.SerialClob;

import static org.assertj.core.api.Assertions.assertThat;

class AuditLogServicePayloadTest {

    @Test
    void convertsOracleClobPayloadToText() throws Exception {
        SerialClob clob = new SerialClob("{\"name\":\"e2e\"}".toCharArray());

        Object payload = AuditLogService.normalizePayload(clob);

        assertThat(payload).isEqualTo("{\"name\":\"e2e\"}");
    }

    @Test
    void keepsPlainTextPayloadUnchanged() {
        assertThat(AuditLogService.normalizePayload("{\"a\":1}")).isEqualTo("{\"a\":1}");
        assertThat(AuditLogService.normalizePayload(null)).isNull();
    }
}