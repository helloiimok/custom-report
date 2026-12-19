/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.license;

import com.customreport.common.BizException;
import com.customreport.common.BizExceptionHandler;
import com.customreport.common.R;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 授权拒绝必须与普通权限 403 可区分，前端据此提示"未开通"而不是"无权限"。
 */
@DisplayName("授权拒绝的可识别原因")
class LicenseDenialReasonTest {

    @Test
    @DisplayName("功能未开通的 403 带授权原因标识")
    void featureDenialCarriesLicenseReason() {
        var denial = LicenseDenial.exception(LicenseFeature.SCHEDULE, "「调度任务」属于商业版功能，当前版本未开通。");

        assertThat(denial.getCode()).isEqualTo(403);
        assertThat(denial.getDetails()).containsEntry("reason", "LICENSE_FEATURE_REQUIRED")
                .containsEntry("feature", "schedule");
    }

    @Test
    @DisplayName("授权拒绝经异常处理返回的响应体仍保留原因标识")
    void featureDenialKeepsReasonInResponseEnvelope() {
        ResponseEntity<R<Map<String, Object>>> response = new BizExceptionHandler()
                .handleBiz(LicenseDenial.exception(LicenseFeature.SCHEDULE, "未开通"));

        assertThat(response.getStatusCode().value()).isEqualTo(403);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getCode()).isEqualTo(403);
        assertThat(response.getBody().getData())
                .containsEntry("reason", "LICENSE_FEATURE_REQUIRED")
                .containsEntry("feature", "schedule");
    }

    @Test
    @DisplayName("普通权限拒绝不带授权原因")
    void ordinaryForbiddenHasNoLicenseReason() {
        var ordinary = new BizException(403, "无权限访问");

        assertThat(ordinary.getDetails()).isNull();
        assertThat(LicenseDenial.isLicenseDenial(ordinary)).isFalse();
        assertThat(LicenseDenial.isLicenseDenial(LicenseDenial.exception(LicenseFeature.PRINT, "未开通")))
                .isTrue();
    }
}
