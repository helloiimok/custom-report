package com.customreport.common.contract;

import com.customreport.infra.exec.ExecutionResult;

import java.util.List;

/** 报表脱敏扩展的共享端口；规则存储与脱敏算法由渠道实现提供。 */
public interface ReportMaskingService {

    ExecutionResult applyMasks(Long reportId, ExecutionResult result);

    /**
     * 对单个值施加一条存量的脱敏规则。
     * <p>
     * 供流式导出等无法持有完整 {@link ExecutionResult} 的路径使用。
     * 默认实现原样返回：无增强脱敏存储的渠道没有规则可言，行为等价于恒等。
     */
    default String maskValue(String value, String maskType, String maskRule) {
        return value;
    }

    List<MaskRule> listMasks(Long reportId);

    void replaceMasks(Long reportId, List<MaskRule> masks);

    record MaskRule(Long id, Long reportId, String columnName, String maskType, String maskRule,
                    Integer sortOrder, java.time.LocalDateTime createdAt) {
        public MaskRule(String columnName, String maskType, String maskRule, Integer sortOrder) {
            this(null, null, columnName, maskType, maskRule, sortOrder, null);
        }
    }
}
