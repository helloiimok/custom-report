/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.unit;

import com.customreport.infra.dialect.ProbeWrapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 任务2.1: 探针包装纯函数 (fix-oracle-dialect-wrapping)
 * 锁三件事: 无 AS 别名(Oracle 合法) / 尾分号剥离 / #{占位符}→NULL
 */
class ProbeWrapperTest {

    private static final String DS45_SQL =
            "select AAB001,AAC001,AAB002,AAB003,AAB018,AAB004,AAB005,AAB007,AAB031,AAB015 from ab10";

    @Test
    @DisplayName("★ 去 AS 别名: 包装结果为 SELECT * FROM (sql) _ds —— Oracle 可解析")
    void wrapsWithoutAsAlias() {
        assertThat(ProbeWrapper.wrapSubquery(DS45_SQL))
                .isEqualTo("SELECT * FROM (" + DS45_SQL + ") ds")
                .doesNotContain("AS ");
    }

    @Test
    @DisplayName("尾分号/多分号/前后空白全部剥离 (用户复制SQL常态)")
    void stripsTrailingSemicolonsAndWhitespace() {
        assertThat(ProbeWrapper.wrapSubquery(DS45_SQL + ";"))
                .isEqualTo("SELECT * FROM (" + DS45_SQL + ") ds");
        assertThat(ProbeWrapper.wrapSubquery(DS45_SQL + ";;  "))
                .isEqualTo("SELECT * FROM (" + DS45_SQL + ") ds");
        assertThat(ProbeWrapper.wrapSubquery("   " + DS45_SQL + "  \n"))
                .isEqualTo("SELECT * FROM (" + DS45_SQL + ") ds");
    }

    @Test
    @DisplayName("#{...} 占位符 → NULL (探针不需要真实参数), 多个逐个替换")
    void replacesPlaceholdersWithNull() {
        String out = ProbeWrapper.wrapSubquery("select * from t where a = #{regionCode} and b = #{userRegion}");
        assertThat(out).doesNotContain("#{");
        assertThat(out).contains("a = NULL").contains("b = NULL");
    }

    @Test
    @DisplayName("probe(): 末尾追加 LIMIT n (方言转换由 SqlExecutor 管线负责)")
    void probeAppendsLimitLast() {
        assertThat(ProbeWrapper.probe(DS45_SQL, 0)).endsWith(") ds LIMIT 0");
        assertThat(ProbeWrapper.probe(DS45_SQL, 10)).endsWith(") ds LIMIT 10");
    }
}
