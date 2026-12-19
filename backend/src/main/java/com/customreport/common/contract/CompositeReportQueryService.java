package com.customreport.common.contract;

import java.util.List;

/** 社区报表 API 所需的合订子报表配置操作。 */
public interface CompositeReportQueryService {

    List<CompositeSubReportRef> listSubReportRefs(Long compositeId);

    List<CompositeSubReportRef> replaceSubReportRefs(Long compositeId, List<Long> subReportIds);
}
