package com.customreport.common.contract;

import com.customreport.infra.exec.ExecutionResult;

import java.io.IOException;
import java.io.OutputStream;

/** 将完整报表结果导出为指定格式。 */
public interface ReportExportService {

    void export(ExecutionResult result, ExportFormat format, String title,
                ExportHeaderConfig header, OutputStream output) throws IOException;
}
