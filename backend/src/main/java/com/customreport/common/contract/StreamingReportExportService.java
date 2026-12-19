package com.customreport.common.contract;

import java.io.IOException;
import java.io.OutputStream;

/** 创建有明确资源生命周期的流式导出会话。 */
public interface StreamingReportExportService {

    StreamingExportSession open(ExportFormat format, OutputStream output, String title,
                                ExportHeaderConfig header) throws IOException;
}
