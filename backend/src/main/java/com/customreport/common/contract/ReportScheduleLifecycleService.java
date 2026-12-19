package com.customreport.common.contract;

/** 报表生命周期所需的调度清理操作。 */
public interface ReportScheduleLifecycleService {

    int deleteSchedulesForReport(Long reportId);
}
