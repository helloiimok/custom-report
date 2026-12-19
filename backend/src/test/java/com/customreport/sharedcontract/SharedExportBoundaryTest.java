package com.customreport.sharedcontract;

import com.customreport.common.contract.ReportExportService;
import com.customreport.common.contract.ReportRenderService;
import com.customreport.common.contract.StreamingReportExportService;
import com.customreport.common.export.SharedReportExportService;
import com.customreport.common.export.SharedStreamingReportExportService;
import com.customreport.common.export.SharedTableRenderService;
import com.customreport.infra.exec.ColumnMeta;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SharedExportBoundaryTest {

    private static final Path MAIN = Path.of("src/main/java/com/customreport");

    @Test
    void sharedExportImplementationsAndRequiredDtosLiveOutsideFeatureModules() throws Exception {
        List<String> requiredTypes = List.of(
                "common/export/ExcelExporter.java",
                "common/export/PdfExporter.java",
                "common/export/StreamingExcelExporter.java",
                "common/export/StreamingPdfExporter.java",
                "common/export/HeaderTableBuilder.java",
                "common/export/StyleSupport.java",
                "common/contract/ExportHeaderConfig.java");
        for (String relative : requiredTypes) {
            assertThat(Files.exists(MAIN.resolve(relative))).as(relative).isTrue();
        }
    }

    @Test
    void sharedExportServicesImplementTheSharedContracts() {
        assertThat(SharedReportExportService.class).isAssignableTo(ReportExportService.class);
        assertThat(SharedStreamingReportExportService.class)
                .isAssignableTo(StreamingReportExportService.class);
        assertThat(SharedTableRenderService.class).isAssignableTo(ReportRenderService.class);
    }

    @Test
    void sharedExportSourcesDoNotImportFeatureModules() throws Exception {
        Path exportRoot = MAIN.resolve("common/export");
        try (var files = Files.walk(exportRoot)) {
            for (Path source : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                String content = Files.readString(source);
                assertThat(content).as(source.toString()).doesNotContain("com.customreport.module.");
            }
        }
    }
}
