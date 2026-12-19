package com.customreport.community;

import com.customreport.common.contract.AssetDatasetQueryService;
import com.customreport.common.contract.ColumnDictionaryService;
import com.customreport.common.contract.ReportExecutionService;
import com.customreport.common.contract.ReportExportService;
import com.customreport.common.contract.ReportRenderService;
import com.customreport.common.contract.ReportStyleService;
import com.customreport.common.contract.StreamingReportExportService;

/** 编译期夹具：社区侧只通过 shared 契约依赖这些能力。 */
public final class CommunityContractConsumer {
    private final AssetDatasetQueryService assetDatasetQueryService;
    private final ReportExportService exportService;
    private final StreamingReportExportService streamingExportService;
    private final ReportRenderService renderService;
    private final ReportStyleService styleService;
    private final ColumnDictionaryService dictionaryService;
    private final ReportExecutionService executionService;

    public CommunityContractConsumer(AssetDatasetQueryService assetDatasetQueryService,
                                    ReportExportService exportService,
                                    StreamingReportExportService streamingExportService,
                                    ReportRenderService renderService,
                                    ReportStyleService styleService,
                                    ColumnDictionaryService dictionaryService,
                                    ReportExecutionService executionService) {
        this.assetDatasetQueryService = assetDatasetQueryService;
        this.exportService = exportService;
        this.streamingExportService = streamingExportService;
        this.renderService = renderService;
        this.styleService = styleService;
        this.dictionaryService = dictionaryService;
        this.executionService = executionService;
    }
}
