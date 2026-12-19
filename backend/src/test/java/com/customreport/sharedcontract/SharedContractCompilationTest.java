package com.customreport.sharedcontract;

import com.customreport.common.contract.AssetDatasetQueryService;
import com.customreport.common.contract.ColumnDictionaryService;
import com.customreport.common.contract.ExportFormat;
import com.customreport.common.contract.ExportHeaderConfig;
import com.customreport.common.contract.ExportResult;
import com.customreport.common.contract.ReportExecutionService;
import com.customreport.common.contract.ReportExportService;
import com.customreport.common.contract.ReportRenderService;
import com.customreport.common.contract.ReportStyleService;
import com.customreport.common.contract.StreamingExportSession;
import com.customreport.common.contract.StreamingReportExportService;
import com.customreport.community.CommunityContractConsumer;
import com.customreport.extended.ExtendedContractConsumer;
import com.customreport.infra.exec.ExecutionResult;
import com.customreport.module.report.dto.ReportExportDefinition;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SharedContractCompilationTest {

    @Test
    void communityAndExtendedCallersCanReferenceTheSameSharedContracts() {
        assertThat(CommunityContractConsumer.class.getDeclaredFields())
                .extracting("type")
                .contains(AssetDatasetQueryService.class, ReportExportService.class,
                        StreamingReportExportService.class, ReportRenderService.class,
                        ReportStyleService.class, ColumnDictionaryService.class,
                        ReportExecutionService.class);
        assertThat(ExtendedContractConsumer.class.getDeclaredFields())
                .extracting("type")
                .contains(ReportExportService.class, StreamingReportExportService.class,
                        ReportRenderService.class, ReportStyleService.class,
                        ColumnDictionaryService.class, ReportExecutionService.class);
        assertThat(ExportHeaderConfig.class).isNotNull();
        assertThat(ExportResult.class).isNotNull();
    }

    @Test
    void contractsExposeFormatSelectionAndScopedStreamingSession() throws Exception {
        ReportExportService.class.getMethod("export", ExecutionResult.class, ExportFormat.class,
                String.class, ExportHeaderConfig.class, OutputStream.class);
        StreamingReportExportService.class.getMethod("open", ExportFormat.class, OutputStream.class,
                String.class, ExportHeaderConfig.class);
        StreamingExportSession.class.getMethod("start", List.class);
        StreamingExportSession.class.getMethod("setStyleMeta", ReportStyleService.StyleMeta.class);
        StreamingExportSession.class.getMethod("writeBatch", List.class);
        StreamingExportSession.class.getMethod("finish");
        assertThat(ExportFormat.values()).contains(ExportFormat.XLSX, ExportFormat.PDF);
    }

    @Test
    void reportExportMaskJsonKeepsLegacyEntityFieldsAndAcceptsThemOnImport() throws Exception {
        ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper()
                .registerModule(new com.fasterxml.jackson.datatype.jsr310.JavaTimeModule());
        String legacy = "{\"masks\":[{\"id\":17,\"reportId\":9,\"columnName\":\"phone\","
                + "\"maskType\":\"MOBILE\",\"maskRule\":null,\"sortOrder\":3,"
                + "\"createdAt\":\"2026-12-01T10:15:30\"}]}";

        ReportExportDefinition imported = mapper.readValue(legacy, ReportExportDefinition.class);
        var output = mapper.valueToTree(imported).path("masks").get(0);

        assertThat(imported.getMasks()).hasSize(1);
        assertThat(output.path("id").asLong()).isEqualTo(17L);
        assertThat(output.path("reportId").asLong()).isEqualTo(9L);
        assertThat(imported.getMasks().get(0).createdAt())
                .isEqualTo(java.time.LocalDateTime.parse("2026-12-01T10:15:30"));
    }

    @Test
    void sharedContractSourcesDoNotDependOnFeatureModules() throws Exception {
        Path contractRoot = Path.of("src/main/java/com/customreport/common/contract");
        try (var files = Files.list(contractRoot)) {
            for (Path source : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                String content = Files.readString(source);
                assertThat(content).as(source.toString()).doesNotContain("com.customreport.module.");
            }
        }
    }
}
