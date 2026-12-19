package com.customreport.unit;

import com.customreport.common.contract.ExportFormat;
import com.customreport.common.contract.ReportExportService;
import com.customreport.common.export.ExcelExporter;
import com.customreport.common.export.PdfExporter;
import com.customreport.common.contract.CompositeReportQueryService;
import com.customreport.common.contract.ReportColumnDictConfigService;
import com.customreport.infra.web.ClientIpResolver;
import com.customreport.module.report.ReportController;
import com.customreport.module.report.ReportService;
import com.customreport.module.report.dto.ReportVO;
import com.customreport.infra.exec.ColumnMeta;
import com.customreport.infra.exec.ExecutionResult;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.ByteArrayOutputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ReportControllerExportContractTest {

    @Test
    void xlsxHttpExportKeepsDataSheetNameHeadersAndCustomHeaderConfiguration() throws Exception {
        ReportService reportService = mock(ReportService.class);
        ReportExportService exportService = mock(ReportExportService.class);
        ReportController controller = new ReportController(reportService,
                mock(CompositeReportQueryService.class), exportService,
                mock(ReportColumnDictConfigService.class), mock(ClientIpResolver.class));
        ExecutionResult result = new ExecutionResult(List.of(new ColumnMeta("A", "A", "text")),
                List.of(List.of("value")), 1, 0L, "SELECT 1");
        ReportVO report = new ReportVO();
        report.setName("测试 报表");
        when(reportService.executeForExport(eq(5L), anyMap(), isNull(), isNull())).thenReturn(result);
        when(reportService.get(5L)).thenReturn(report);
        doAnswer(invocation -> {
            java.io.OutputStream output = invocation.getArgument(4);
            output.write("xlsx".getBytes(StandardCharsets.UTF_8));
            return null;
        }).when(exportService).export(eq(result), eq(ExportFormat.XLSX), eq("Data"), any(), any());
        MockHttpServletResponse response = new MockHttpServletResponse();

        controller.export(5L, null, null, null,
                "{\"nodes\":[{\"columnName\":\"A\",\"label\":\"自定义\"}]}",
                Map.of(), response);

        assertThat(response.getContentType())
                .contains("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        assertThat(response.getCharacterEncoding()).isEqualTo("utf-8");
        assertThat(response.getHeader("Content-disposition"))
                .isEqualTo("attachment;filename*=utf-8''"
                        + URLEncoder.encode("测试 报表", StandardCharsets.UTF_8).replace("+", "%20")
                        + ".xlsx");
        assertThat(response.getContentAsString()).isEqualTo("xlsx");
        var captor = org.mockito.ArgumentCaptor.forClass(
                com.customreport.common.contract.ExportHeaderConfig.class);
        verify(exportService).export(eq(result), eq(ExportFormat.XLSX), eq("Data"), captor.capture(), any());
        assertThat(captor.getValue().getNodes()).hasSize(1);
        assertThat(captor.getValue().getNodes().get(0).getLabel()).isEqualTo("自定义");
    }
}
