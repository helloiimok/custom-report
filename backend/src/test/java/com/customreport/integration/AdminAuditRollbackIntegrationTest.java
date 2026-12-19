/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.integration;

import com.customreport.infra.audit.AuditService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Transactional(propagation = Propagation.NOT_SUPPORTED)
class AdminAuditRollbackIntegrationTest extends AbstractIntegrationTest {

    private static final String DATASOURCE_NAME_PREFIX = "cr-p0-04-rollback-";

    @Autowired
    private ObjectMapper objectMapper;

    @MockBean
    private AuditService auditService;

    @BeforeEach
    void cleanBefore() {
        cleanTestData();
    }

    @AfterEach
    void cleanAfter() {
        cleanTestData();
    }

    @Test
    void failedSynchronousAuditRollsBackDatasourceAndKeepsOriginalError() throws Exception {
        String name = DATASOURCE_NAME_PREFIX + System.nanoTime();
        doThrow(new IllegalStateException("audit database unavailable"))
            .when(auditService).logSync(
                any(), any(), anyString(), anyString(), any(), any(),
                any(), any(), any(), anyBoolean(), any(), anyInt());

        mockMvc.perform(post("/api/datasources")
                .with(authentication(mockSuperAdminAuthentication()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "name", name,
                    "dbType", "postgresql",
                    "jdbcUrl", "jdbc:postgresql://db.internal:5432/report",
                    "username", "secret-user",
                    "password", "secret-password",
                    "driverClass", "org.postgresql.Driver",
                    "maxPoolSize", 2,
                    "status", 1
                ))))
            .andExpect(status().isInternalServerError())
            .andExpect(jsonPath("$.code").value(500))
            .andExpect(jsonPath("$.message").value("服务器内部错误，请联系管理员"));

        Long datasourceCount = jdbcTemplate.queryForObject(
            "SELECT count(*) FROM datasource WHERE name = ?", Long.class, name);
        assertThat(datasourceCount).isZero();
        verify(auditService).logFailureIndependent(
            any(), any(), anyString(), anyString(), any(), any(),
            any(), any(), any(), anyString(), anyInt());
    }

    private void cleanTestData() {
        jdbcTemplate.update(
            "DELETE FROM datasource WHERE name LIKE ?", DATASOURCE_NAME_PREFIX + "%");
    }
}
