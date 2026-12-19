package com.customreport.sharedcontract;

import com.customreport.common.contract.ColumnDictionaryService;
import com.customreport.common.contract.ReportMaskingService;
import com.customreport.common.contract.ReportStyleService;
import com.customreport.common.contract.StreamingReportExportService;
import com.customreport.module.exporttask.service.ExportTaskExecutor;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Parameter;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

class ExportTaskExecutorSharedContractTest {

    @Test
    void asynchronousExportExecutorDependsOnSharedStreamingContract() throws Exception {
        String contractName = StreamingReportExportService.class.getName();
        assertThat(Arrays.stream(ExportTaskExecutor.class.getDeclaredFields())
                .map(field -> field.getType().getName()))
                .contains(contractName);

        Parameter[] constructorParameters = ExportTaskExecutor.class.getConstructors()[0].getParameters();
        assertThat(Arrays.stream(constructorParameters)
                .map(parameter -> parameter.getType().getName()))
                .contains(contractName);
    }

    @Test
    void communityReportConsumerDependsOnSharedMaskingContract() {
        assertThat(Arrays.stream(com.customreport.module.report.ReportService.class.getDeclaredFields())
                .map(Field::getType))
                .contains(ReportMaskingService.class);
    }

    @Test
    void communityReportAndExportConsumersDependOnSharedDictionaryAndStyleContracts() throws Exception {
        assertThat(Arrays.stream(ExportTaskExecutor.class.getDeclaredFields())
                .map(Field::getType))
                .contains(ColumnDictionaryService.class, ReportStyleService.class);
        assertThat(Arrays.stream(com.customreport.module.report.ReportService.class.getDeclaredFields())
                .map(Field::getType))
                .contains(ColumnDictionaryService.class, ReportStyleService.class);
    }
}
