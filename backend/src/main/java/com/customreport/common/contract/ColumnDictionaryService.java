package com.customreport.common.contract;

import com.customreport.infra.exec.ExecutionResult;

import java.util.Map;

/** 报表列字典转换契约；不暴露字典实体、动态字典实体或 Mapper。 */
public interface ColumnDictionaryService {

    void applyTransforms(Long reportId, ExecutionResult result);

    Map<String, Map<String, String>> buildDictValueMaps(Long reportId);

    String toStorageValue(Long reportId, String columnName, String displayValue);
}
