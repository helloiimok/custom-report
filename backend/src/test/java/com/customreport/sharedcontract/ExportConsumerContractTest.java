package com.customreport.sharedcontract;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ExportConsumerContractTest {

    @Test
    void reportAndIntegrationConsumersUseSharedExportContractsInsteadOfConcreteExporters() throws Exception {
        List<String> consumers = List.of(
                "module/report/ReportController.java",
                "module/embed/EmbedController.java",
                "module/subscription/service/SubscriptionExecutor.java",
                "module/schedule/handler/ReportHandler.java",
                "module/integration/OpenApiController.java");
        for (String consumer : consumers) {
            String source = Files.readString(Path.of("src/main/java/com/customreport", consumer));
            assertThat(source).as(consumer)
                    .doesNotContain("common.export.ExcelExporter", "common.export.PdfExporter")
                    .contains("common.contract.ReportExportService");
        }
    }
}
