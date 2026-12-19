/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.unit;

import com.customreport.common.SecretPolicy;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("SecretPolicy - runtime secret gate")
class SecretPolicyTest {

    @ParameterizedTest
    @ValueSource(strings = {
        "",
        " ",
        "short",
        "0123456789abcdef0123456789abcdef",
        "change-me-in-production",
        "change-me-to-32-byte-secret-key!!",
        "your-32-byte-secret-key-here!",
        "<required-secret-with-32-characters>",
        "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
    })
    void rejectsUnsafeSecrets(String value) {
        assertThatThrownBy(() -> SecretPolicy.requireSecret("TEST_SECRET", value, 32))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("TEST_SECRET");
    }

    @Test
    void acceptsStrongRuntimeSecret() {
        String value = "aB3!dE6@hJ9#mN2$pQ5%tU8&wX1*zC4-7";
        assertThat(SecretPolicy.requireSecret("TEST_SECRET", value, 32)).isEqualTo(value);
    }

    @Test
    void acceptsKnownWeakSecretForDecryptionOnly() {
        String value = "0123456789abcdef0123456789abcdef";

        assertThatThrownBy(() -> SecretPolicy.requireSecret("TEST_SECRET", value, 16))
            .isInstanceOf(IllegalStateException.class);
        assertThat(SecretPolicy.requireDecryptionSecret("TEST_SECRET", value, 16))
            .isEqualTo(value);
    }

    @Test
    void rejectsMissingOrShortDecryptionSecret() {
        assertThatThrownBy(() ->
            SecretPolicy.requireDecryptionSecret("TEST_SECRET", null, 16))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("未设置");
        assertThatThrownBy(() ->
            SecretPolicy.requireDecryptionSecret("TEST_SECRET", "short", 16))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("长度不足");
    }
}
