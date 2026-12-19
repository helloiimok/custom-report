package com.customreport.unit;

import com.customreport.common.contract.*;
import com.customreport.infra.audit.AuditService;
import com.customreport.infra.exec.SqlExecutor;
import com.customreport.module.dataset.service.DatasetRefExpander;
import com.customreport.module.datasource.mapper.DatasourceMapper;
import com.customreport.module.executionlog.ExecutionLogService;
import com.customreport.module.message.service.NotificationService;
import com.customreport.module.permission.service.PermissionService;
import com.customreport.module.report.ReportService;
import com.customreport.module.report.dto.ReportExportDefinition;
import com.customreport.module.report.dto.ReportRequest;
import com.customreport.module.report.dto.ReportVO;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.customreport.module.report.entity.ReportDefinition;
import com.customreport.module.report.mapper.ReportDefinitionMapper;
import com.customreport.module.report.mapper.ReportParamMapper;
import com.customreport.module.report.service.ReportExecutableService;
import com.customreport.common.contract.ReportVersionLifecycleService;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ReportServiceCompositeContractTest {

    @Test
    void createCompositeReportUsesSharedReplacementPortAndReturnsCreatedId() {
        ReportDefinitionMapper definitions = mock(ReportDefinitionMapper.class);
        CompositeReportQueryService composites = mock(CompositeReportQueryService.class);
        when(definitions.insert(any(ReportDefinition.class))).thenAnswer(invocation -> {
            invocation.<ReportDefinition>getArgument(0).setId(90L);
            return 1;
        });
        ReportService service = service(definitions, composites, mock(ReportParamMapper.class));
        ReportRequest request = new ReportRequest();
        request.setIsComposite(true);
        request.setName("组合报表");
        request.setSubReportIds(List.of(12L, 13L));

        Long id = service.create(request);

        assertThat(id).isEqualTo(90L);
        verify(composites).replaceSubReportRefs(90L, List.of(12L, 13L));
    }

    @Test
    void exportCompositeDefinitionKeepsOrderedSubReportIds() {
        ReportDefinitionMapper definitions = mock(ReportDefinitionMapper.class);
        CompositeReportQueryService composites = mock(CompositeReportQueryService.class);
        ReportParamMapper params = mock(ReportParamMapper.class);
        ReportDefinition definition = new ReportDefinition();
        definition.setId(90L);
        definition.setName("组合报表");
        definition.setIsComposite(true);
        when(definitions.selectById(90L)).thenReturn(definition);
        when(params.selectByReportId(90L)).thenReturn(List.of());
        when(composites.listSubReportRefs(90L)).thenReturn(List.of(
                new CompositeSubReportRef(1L, 12L, "Revenue", "revenue", 0),
                new CompositeSubReportRef(2L, 13L, "Costs", "costs", 1)));
        ReportService service = service(definitions, composites, params);

        ReportExportDefinition exported = service.exportDefinition(90L);

        assertThat(exported.getSubReportIds()).containsExactly(12L, 13L);
    }

    @Test
    void getCompositeReportUsesSharedReferenceDtoAndKeepsJsonFields() throws Exception {
        ReportDefinitionMapper definitions = mock(ReportDefinitionMapper.class);
        CompositeReportQueryService composites = mock(CompositeReportQueryService.class);
        ReportParamMapper params = mock(ReportParamMapper.class);
        ReportDefinition definition = new ReportDefinition();
        definition.setId(90L);
        definition.setIsComposite(true);
        when(definitions.selectById(90L)).thenReturn(definition);
        when(params.selectByReportId(90L)).thenReturn(List.of());
        when(composites.listSubReportRefs(90L)).thenReturn(List.of(
                new CompositeSubReportRef(1L, 12L, "Revenue", "revenue", 0),
                new CompositeSubReportRef(2L, 13L, "Costs", "costs", 1)));
        ReportService service = service(definitions, composites, params);

        ReportVO report = service.get(90L);
        JsonNode json = new ObjectMapper().valueToTree(report);

        assertThat(report.getSubReports()).containsExactly(
                new CompositeSubReportRef(1L, 12L, "Revenue", "revenue", 0),
                new CompositeSubReportRef(2L, 13L, "Costs", "costs", 1));
        assertThat(json.get("subReports").get(0).fieldNames()).toIterable().containsExactlyInAnyOrder(
                "id", "subReportId", "subReportName", "subReportCode", "sortOrder");
        assertThat(json.get("subReports").get(1).get("subReportId").asLong()).isEqualTo(13L);
    }

    private static ReportService service(ReportDefinitionMapper definitions,
                                        CompositeReportQueryService composites,
                                        ReportParamMapper params) {
        return new ReportService(
                definitions,
                params,
                mock(DatasourceMapper.class),
                mock(SqlExecutor.class),
                mock(ReportStyleService.class),
                mock(AuditService.class),
                composites,
                mock(ReportMaskingService.class),
                mock(ColumnDictionaryService.class),
                mock(PermissionService.class),
                mock(ExecutionLogService.class),
                mock(ReportScheduleLifecycleService.class),
                mock(NotificationService.class),
                mock(ReportVersionLifecycleService.class),
                mock(ReportExecutableService.class),
                mock(DatasetRefExpander.class),
                mock(ResourceCreationQuota.class));
    }
}
