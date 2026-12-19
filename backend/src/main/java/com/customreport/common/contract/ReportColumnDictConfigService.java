package com.customreport.common.contract;

import java.util.List;

/** 报表列转换配置的查询与全量替换契约。 */
public interface ReportColumnDictConfigService {

    List<ReportColumnDictConfig> listConfigs(Long reportId);

    void replaceConfigs(Long reportId, List<ReportColumnDictConfig> configs);
}
