package com.customreport.unit;

import com.customreport.common.contract.CompositeReportQueryService;
import com.customreport.common.contract.ReportColumnDictConfig;
import com.customreport.common.contract.ReportExportService;
import com.customreport.infra.web.ClientIpResolver;
import com.customreport.module.columndict.entity.ReportColumnDict;
import com.customreport.module.columndict.mapper.ReportColumnDictMapper;
import com.customreport.module.columndict.service.ReportColumnDictService;
import com.customreport.module.report.ReportController;
import com.customreport.module.report.ReportService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

class ReportColumnDictHttpContractTest {

    @Test
    void getAndPutKeepEnvelopeAndSixFieldJsonContract() throws Exception {
        ReportColumnDictMapper mapper = mock(ReportColumnDictMapper.class);
        ReportColumnDict entity = new ReportColumnDict();
        entity.setId(31L);
        entity.setReportId(9L);
        entity.setColumnName("gender");
        entity.setDictCode("gender_dict");
        entity.setDateFormat(null);
        entity.setSortOrder(2);
        when(mapper.selectByReportId(9L)).thenReturn(List.of(entity));
        ReportColumnDictService configService = new ReportColumnDictService(mapper, null, new ObjectMapper());
        ReportController controller = new ReportController(mock(ReportService.class),
                mock(CompositeReportQueryService.class), mock(ReportExportService.class),
                configService, mock(ClientIpResolver.class));
        MockMvc mvc = standaloneSetup(controller).build();

        String response = mvc.perform(get("/api/reports/9/column-dicts"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        JsonNode body = new ObjectMapper().readTree(response);
        assertThat(body.get("code").asInt()).isZero();
        assertThat(body.get("message").asText()).isEqualTo("ok");
        JsonNode item = body.get("data").get(0);
        assertThat(item.fieldNames()).toIterable().containsExactlyInAnyOrder(
                "id", "reportId", "columnName", "dictCode", "dateFormat", "sortOrder");
        assertThat(item.get("id").asLong()).isEqualTo(31L);
        assertThat(item.get("reportId").asLong()).isEqualTo(9L);
        assertThat(item.get("columnName").asText()).isEqualTo("gender");
        assertThat(item.get("dictCode").asText()).isEqualTo("gender_dict");
        assertThat(item.get("dateFormat").isNull()).isTrue();
        assertThat(item.get("sortOrder").asInt()).isEqualTo(2);

        String request = "[{\"id\":701,\"reportId\":801,\"columnName\":\"first\",\"dictCode\":\"dict_a\",\"dateFormat\":null,\"sortOrder\":88},"
                + "{\"id\":702,\"reportId\":802,\"columnName\":\"last\",\"dictCode\":null,\"dateFormat\":\"yyyy\",\"sortOrder\":91}]";
        mvc.perform(put("/api/reports/9/column-dicts").contentType("application/json").content(request))
                .andExpect(status().isOk());
        InOrder order = inOrder(mapper);
        order.verify(mapper).deleteByReportId(9L);
        var inserted = org.mockito.ArgumentCaptor.forClass(ReportColumnDict.class);
        order.verify(mapper, times(2)).insert(inserted.capture());
        assertThat(inserted.getAllValues()).extracting(ReportColumnDict::getColumnName)
                .containsExactly("first", "last");
        assertThat(inserted.getAllValues()).extracting(ReportColumnDict::getDictCode)
                .containsExactly("dict_a", null);
        assertThat(inserted.getAllValues()).extracting(ReportColumnDict::getDateFormat)
                .containsExactly(null, "yyyy");
        assertThat(inserted.getAllValues()).extracting(ReportColumnDict::getId)
                .containsExactly(null, null);
        assertThat(inserted.getAllValues()).extracting(ReportColumnDict::getReportId)
                .containsExactly(9L, 9L);
        assertThat(inserted.getAllValues()).extracting(ReportColumnDict::getSortOrder)
                .containsExactly(0, 1);
    }
}
