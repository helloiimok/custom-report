package com.customreport.common.contract;

import com.customreport.infra.exec.ExecutionResult;
import com.customreport.infra.exec.RowConsumer;

import java.util.Map;

/** 参数化报表 SQL 执行契约，具体数据源解析与安全策略由共享实现负责。 */
public interface ReportExecutionService {

    ExecutionResult execute(Long datasourceId, String sqlTemplate,
                            Map<String, Object> params, Integer maxRows, Integer timeoutSec);

    int streamExecute(Long datasourceId, String sqlTemplate, Map<String, Object> params,
                      int batchSize, RowConsumer consumer);

    long count(Long datasourceId, String sqlTemplate, Map<String, Object> params);
}
