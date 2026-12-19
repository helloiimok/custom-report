package com.customreport.common.contract;

import com.customreport.infra.exec.ColumnMeta;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.List;
import java.util.Map;

/** 条件样式求值结果与共享服务契约，不暴露规则实体或 Mapper。 */
public interface ReportStyleService {

    StyleMeta evaluate(Long reportId, List<ColumnMeta> columns, List<List<Object>> rows);

    record StyleMeta(List<JsonNode> styleDefs, Map<String, List<int[]>> cells) {}
}
