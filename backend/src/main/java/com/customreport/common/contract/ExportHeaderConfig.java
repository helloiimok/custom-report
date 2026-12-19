package com.customreport.common.contract;

import lombok.Data;

import java.util.List;

/** 导出表头与列选择配置，保持前端 nodes/columnName/label/parentLabel JSON 结构。 */
@Data
public class ExportHeaderConfig {

    private List<HeaderNode> nodes;

    @Data
    public static class HeaderNode {
        private String columnName;
        private String label;
        private String parentLabel;
    }
}
