package com.customreport.unit;

import com.customreport.common.contract.CompositeReportQueryService;
import com.customreport.common.contract.CompositeSubReportRef;
import com.customreport.common.contract.ReportColumnDictConfigService;
import com.customreport.common.contract.ReportExportService;
import com.customreport.infra.web.ClientIpResolver;
import com.customreport.module.report.ReportController;
import com.customreport.module.report.ReportService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

class ReportControllerCompositeContractTest {

    @Test
    void subReportEndpointsKeepExistingJsonFieldsAndOrderedReplacementContract() throws Exception {
        CompositeReportQueryService composite = mock(CompositeReportQueryService.class);
        CompositeSubReportRef first = new CompositeSubReportRef(41L, 12L, "Revenue", "revenue", 0);
        CompositeSubReportRef second = new CompositeSubReportRef(42L, 13L, "Costs", "costs", 1);
        when(composite.listSubReportRefs(9L)).thenReturn(List.of(first, second));
        when(composite.replaceSubReportRefs(9L, List.of(12L, 13L))).thenReturn(List.of(first, second));
        ReportController controller = new ReportController(mock(ReportService.class), composite,
                mock(ReportExportService.class), mock(ReportColumnDictConfigService.class),
                mock(ClientIpResolver.class));
        MockMvc mvc = standaloneSetup(controller).build();
        ObjectMapper json = new ObjectMapper();

        String getBody = mvc.perform(get("/api/reports/9/sub-reports"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        JsonNode response = json.readTree(getBody);
        assertThat(response.get("code").asInt()).isZero();
        assertThat(response.get("message").asText()).isEqualTo("ok");
        JsonNode firstJson = response.get("data").get(0);
        assertThat(firstJson.fieldNames()).toIterable().containsExactlyInAnyOrder(
                "id", "subReportId", "subReportName", "subReportCode", "sortOrder");
        assertThat(firstJson.get("id").asLong()).isEqualTo(41L);
        assertThat(firstJson.get("subReportId").asLong()).isEqualTo(12L);
        assertThat(firstJson.get("subReportName").asText()).isEqualTo("Revenue");
        assertThat(firstJson.get("subReportCode").asText()).isEqualTo("revenue");
        assertThat(firstJson.get("sortOrder").asInt()).isZero();
        assertThat(response.get("data").get(1).get("subReportId").asLong()).isEqualTo(13L);

        String putBody = mvc.perform(put("/api/reports/9/sub-reports")
                        .contentType("application/json").content("[12,13]"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        JsonNode putResponse = json.readTree(putBody);
        assertThat(putResponse.get("code").asInt()).isZero();
        assertThat(putResponse.get("data").get(0).get("subReportName").asText()).isEqualTo("Revenue");
        verify(composite).replaceSubReportRefs(9L, List.of(12L, 13L));
    }
}
