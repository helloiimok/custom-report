/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.license;

import com.customreport.common.BizExceptionHandler;
import com.customreport.common.contract.TenantFeatureEntitlements;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

class LicenseHttpFeatureGateTest {

    private final LicenseService licenseService = mock(LicenseService.class);
    private final TenantFeatureEntitlements entitlementService = mock(TenantFeatureEntitlements.class);
    private final FeatureEndpoint endpoint = new FeatureEndpoint();
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        var guard = new LicenseFeatureGuard(licenseService, entitlementService);
        mvc = standaloneSetup(endpoint)
                .addInterceptors(new LicenseFeatureInterceptor(guard))
                .setControllerAdvice(new BizExceptionHandler())
                .build();
        endpoint.invocations = 0;
    }

    @Test
    void missingDeploymentFeatureReturnsHttp403WithoutCallingController() throws Exception {
        doThrow(new com.customreport.common.BizException(403, "数据采集需要商业授权"))
                .when(licenseService).requireFeature(LicenseFeature.DATA_COLLECTION);

        mvc.perform(get("/api/license-test/collection").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        assertThat(endpoint.invocations).isZero();
    }

    @Test
    void licensedFeatureReachesController() throws Exception {
        mvc.perform(get("/api/license-test/collection").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ok").value(true));

        assertThat(endpoint.invocations).isEqualTo(1);
    }

    @Test
    void approvalRouteUsesApprovalFeatureKey() throws Exception {
        doThrow(new com.customreport.common.BizException(403, "审批与请假需要商业授权"))
                .when(licenseService).requireFeature(LicenseFeature.APPROVAL);

        mvc.perform(get("/api/license-test/approval").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        assertThat(endpoint.invocations).isZero();
    }

    @RestController
    @RequestMapping("/api/license-test")
    static class FeatureEndpoint {
        private int invocations;

        @RequiresFeature(LicenseFeature.DATA_COLLECTION)
        @GetMapping("/collection")
        public java.util.Map<String, Object> collection() {
            invocations++;
            return java.util.Map.of("ok", true);
        }

        @RequiresFeature(LicenseFeature.APPROVAL)
        @GetMapping("/approval")
        public java.util.Map<String, Object> approval() {
            invocations++;
            return java.util.Map.of("ok", true);
        }
    }
}
