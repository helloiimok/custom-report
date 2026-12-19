package com.customreport.extended;

import com.customreport.common.contract.ColumnDictionaryService;
import com.customreport.common.contract.ReportExecutionService;
import com.customreport.common.contract.ReportExportService;
import com.customreport.common.contract.ReportRenderService;
import com.customreport.common.contract.ReportStyleService;
import com.customreport.common.contract.StreamingReportExportService;

/** 编译期夹具：增强侧复用相同 shared 契约，不复制基础接口。 */
public final class ExtendedContractConsumer {
    private final ReportExportService exportService;
    private final StreamingReportExportService streamingExportService;
    private final ReportRenderService renderService;
    private final ReportStyleService styleService;
    private final ColumnDictionaryService dictionaryService;
    private final ReportExecutionService executionService;

    public ExtendedContractConsumer(ReportExportService exportService,
                                   StreamingReportExportService streamingExportService,
                                   ReportRenderService renderService,
                                   ReportStyleService styleService,
                                   ColumnDictionaryService dictionaryService,
                                   ReportExecutionService executionService) {
        this.exportService = exportService;
        this.streamingExportService = streamingExportService;
        this.renderService = renderService;
        this.styleService = styleService;
        this.dictionaryService = dictionaryService;
        this.executionService = executionService;
    }
}
