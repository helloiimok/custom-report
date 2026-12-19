package com.customreport.unit;

import com.customreport.common.contract.ResourceCreationQuota;
import com.customreport.common.BizException;
import com.customreport.common.contract.ColumnDictionaryService;
import com.customreport.common.contract.CompositeReportQueryService;
import com.customreport.common.contract.ReportMaskingService;
import com.customreport.common.contract.ReportScheduleLifecycleService;
import com.customreport.common.contract.ReportVersionLifecycleService;
import com.customreport.common.contract.ReportStyleService;
import com.customreport.infra.audit.AuditService;
import com.customreport.infra.exec.SqlExecutor;
import com.customreport.module.dataset.service.DatasetRefExpander;
import com.customreport.module.datasource.mapper.DatasourceMapper;
import com.customreport.module.executionlog.ExecutionLogService;
import com.customreport.module.message.service.NotificationService;
import com.customreport.module.permission.service.PermissionService;
import com.customreport.module.report.ReportService;
import com.customreport.module.report.entity.ReportDefinition;
import com.customreport.module.report.mapper.ReportDefinitionMapper;
import com.customreport.module.report.mapper.ReportParamMapper;
import com.customreport.module.report.service.ReportExecutableService;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class ReportServiceScheduleBoundaryTest {

    @Test
    void deleteCleansSchedulesBeforeDeletingReport() {
        ReportDefinitionMapper definitions = mock(ReportDefinitionMapper.class);
        ReportParamMapper params = mock(ReportParamMapper.class);
        ReportScheduleLifecycleService schedules = mock(ReportScheduleLifecycleService.class);
        ReportDefinition report = new ReportDefinition();
        report.setId(90L);
        when(definitions.selectById(90L)).thenReturn(report);
        ReportService service = service(definitions, params, schedules, mock(PermissionService.class));

        service.delete(90L);

        InOrder order = inOrder(schedules, definitions);
        order.verify(schedules).deleteSchedulesForReport(90L);
        order.verify(definitions).deleteById(90L);
    }

    @Test
    void deleteDoesNotCleanSchedulesWhenReportDoesNotExist() {
        ReportDefinitionMapper definitions = mock(ReportDefinitionMapper.class);
        ReportScheduleLifecycleService schedules = mock(ReportScheduleLifecycleService.class);
        when(definitions.selectById(90L)).thenReturn(null);
        ReportService service = service(definitions, mock(ReportParamMapper.class),
                schedules, mock(PermissionService.class));

        assertThatThrownBy(() -> service.delete(90L))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("报表不存在");

        verifyNoInteractions(schedules);
        verify(definitions, never()).deleteById(any(Long.class));
    }

    @Test
    void deleteDoesNotCleanSchedulesWhenAccessIsDenied() {
        ReportDefinitionMapper definitions = mock(ReportDefinitionMapper.class);
        ReportScheduleLifecycleService schedules = mock(ReportScheduleLifecycleService.class);
        ReportDefinition report = new ReportDefinition();
        report.setId(90L);
        when(definitions.selectById(90L)).thenReturn(report);
        PermissionService permissions = mock(PermissionService.class);
        doThrow(new BizException(403, "forbidden")).when(permissions).ensureCanAccessReport(report);
        ReportService service = service(definitions, mock(ReportParamMapper.class), schedules, permissions);

        assertThatThrownBy(() -> service.delete(90L)).isInstanceOf(BizException.class);

        verifyNoInteractions(schedules);
        verify(definitions, never()).deleteById(any(Long.class));
    }

    @Test
    void scheduleCleanupFailurePreventsReportDeletion() {
        ReportDefinitionMapper definitions = mock(ReportDefinitionMapper.class);
        ReportScheduleLifecycleService schedules = mock(ReportScheduleLifecycleService.class);
        ReportDefinition report = new ReportDefinition();
        report.setId(90L);
        when(definitions.selectById(90L)).thenReturn(report);
        doThrow(new IllegalStateException("schedule cleanup failed"))
                .when(schedules).deleteSchedulesForReport(90L);
        ReportService service = service(definitions, mock(ReportParamMapper.class),
                schedules, mock(PermissionService.class));

        assertThatThrownBy(() -> service.delete(90L))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("schedule cleanup failed");

        verify(definitions, never()).deleteById(any(Long.class));
    }

    private static ReportService service(ReportDefinitionMapper definitions,
                                         ReportParamMapper params,
                                         ReportScheduleLifecycleService schedules,
                                         PermissionService permissions) {
        return new ReportService(
                definitions,
                params,
                mock(DatasourceMapper.class),
                mock(SqlExecutor.class),
                mock(ReportStyleService.class),
                mock(AuditService.class),
                mock(CompositeReportQueryService.class),
                mock(ReportMaskingService.class),
                mock(ColumnDictionaryService.class),
                permissions,
                mock(ExecutionLogService.class),
                schedules,
                mock(NotificationService.class),
                mock(ReportVersionLifecycleService.class),
                mock(ReportExecutableService.class),
                mock(DatasetRefExpander.class),
                mock(ResourceCreationQuota.class));
    }
}
