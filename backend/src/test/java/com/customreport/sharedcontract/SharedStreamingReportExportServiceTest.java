package com.customreport.sharedcontract;

import com.customreport.common.contract.ExportFormat;
import com.customreport.common.contract.ExportHeaderConfig;
import com.customreport.common.contract.StreamingExportSession;
import com.customreport.common.export.SharedStreamingReportExportService;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;

import static org.assertj.core.api.Assertions.assertThat;

class SharedStreamingReportExportServiceTest {

    @Test
    void opensExcelAndPdfSessionsUsingSharedLifecycleContract() throws Exception {
        SharedStreamingReportExportService service = new SharedStreamingReportExportService();
        for (ExportFormat format : ExportFormat.values()) {
            StreamingExportSession session = service.open(format, new ByteArrayOutputStream(),
                    "report", new ExportHeaderConfig());
            assertThat(session).isNotNull();
            assertThat(session).isInstanceOf(StreamingExportSession.class);
            session.close();
        }
    }
}
