/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.license;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("商业授权功能目录")
class LicenseFeatureTest {

    @Test
    @DisplayName("包含完整产品明确规划的全部功能 key")
    void shouldRegisterAllEnterpriseFeatureKeys() {
        Set<String> expected = Set.of(
                "schedule", "subscription", "alert", "embed", "openapi", "mask",
                "lineage", "print", "excel_template", "publish", "datacollection",
                "approval", "screen", "ai", "identity", "tenant", "notify");

        Set<String> actual = Arrays.stream(LicenseFeature.values())
                .map(LicenseFeature::getKey)
                .collect(Collectors.toSet());

        assertThat(actual).containsExactlyInAnyOrderElementsOf(expected);
        expected.forEach(key -> assertThat(LicenseFeature.fromKey(key))
                .as("功能 key %s 必须可解析", key)
                .isNotNull());
    }
}
