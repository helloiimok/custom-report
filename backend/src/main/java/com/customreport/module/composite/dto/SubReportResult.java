/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.composite.dto;

import com.customreport.module.report.dto.ExecuteResponse;
import lombok.Data;

@Data
public class SubReportResult {
    private Long subReportId;
    private String subReportName;
    private String subReportCode;
    private boolean success;
    private String errorMessage;
    private ExecuteResponse data;

    public static SubReportResult ok(Long subReportId, String name, String code, ExecuteResponse data) {
        SubReportResult r = new SubReportResult();
        r.setSubReportId(subReportId);
        r.setSubReportName(name);
        r.setSubReportCode(code);
        r.setSuccess(true);
        r.setData(data);
        return r;
    }

    public static SubReportResult fail(Long subReportId, String name, String code, String error) {
        SubReportResult r = new SubReportResult();
        r.setSubReportId(subReportId);
        r.setSubReportName(name);
        r.setSubReportCode(code);
        r.setSuccess(false);
        r.setErrorMessage(error);
        return r;
    }
}
