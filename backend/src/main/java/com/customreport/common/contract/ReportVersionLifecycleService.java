package com.customreport.common.contract;

public interface ReportVersionLifecycleService {
    void createSnapshot(Long reportId, String changeType, String changeSummary);

    /** 基础报表变更的自动快照只在对应商业功能可用时执行。 */
    default void createSnapshotIfFeatureEnabled(Long reportId, String changeType, String changeSummary) {
        createSnapshot(reportId, changeType, changeSummary);
    }
}
