/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.sharedcontract;

import com.customreport.common.SchemaSummaryHash;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SchemaSummaryHashTest {

    private static final String PUBLISHED_HASH =
            "b549a5eb6a43146329522e9f80b9dba8f3d388d6d27ac4457dc0ae72cf1980d5";

    @Test
    void matchesPublishedHashAcrossNestedKeyOrderAndWhitespace() {
        assertThat(SchemaSummaryHash.of("""
                { "name": "采集", "b": [2, 1], "a": { "z": 0, "a": 1 } }
                """)).isEqualTo(PUBLISHED_HASH);
        assertThat(SchemaSummaryHash.of("""
                {"a":{"a":1,"z":0},"b":[2,1],"name":"采集"}
                """)).isEqualTo(PUBLISHED_HASH);
    }

    @Test
    void keepsArrayOrderSignificant() {
        assertThat(SchemaSummaryHash.of("""
                {"a":{"a":1,"z":0},"b":[1,2],"name":"采集"}
                """)).isNotEqualTo(PUBLISHED_HASH);
    }

    @Test
    void handlesMissingAndInvalidSummariesAsBefore() {
        assertThat(SchemaSummaryHash.of(null)).isNull();
        assertThat(SchemaSummaryHash.of(" \t\n")).isNull();
        assertThatThrownBy(() -> SchemaSummaryHash.of("{"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("采集结构摘要不是合法 JSON");
    }
}
