package com.customreport.common.contract;

import com.customreport.infra.exec.ColumnMeta;

import java.io.IOException;
import java.util.List;

/** 单次流式导出会话，封装开始、批写入和结束的状态。 */
public interface StreamingExportSession extends AutoCloseable {

    void start(List<ColumnMeta> columns) throws IOException;

    void setStyleMeta(ReportStyleService.StyleMeta styleMeta);

    void writeBatch(List<List<Object>> batch) throws IOException;

    void finish() throws IOException;

    @Override
    void close() throws IOException;
}
