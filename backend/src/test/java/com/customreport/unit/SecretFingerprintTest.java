/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.unit;

import com.customreport.common.SecretFingerprint;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SecretFingerprintTest {

    @Test
    void digestIsStableFullSha256WithoutRawSecret() {
        String secret = "access-token-with-enough-entropy";

        String digest = SecretFingerprint.digest(secret);

        assertThat(digest)
            .isEqualTo("278d573d265dba27e9578444721494d47709afe02e78e8174e60250a7b91057d")
            .hasSize(64)
            .doesNotContain(secret);
        assertThat(SecretFingerprint.digest(secret)).isEqualTo(digest);
    }

    @Test
    void nullAndBlankSecretsHaveNoDigest() {
        assertThat(SecretFingerprint.digest(null)).isNull();
        assertThat(SecretFingerprint.digest("")).isNull();
        assertThat(SecretFingerprint.digest("   ")).isNull();
        assertThat(SecretFingerprint.of(null)).isNull();
        assertThat(SecretFingerprint.maskedDigest(null)).isNull();
        assertThat(SecretFingerprint.maskedDigest(" ")).isNull();
    }

    @Test
    void logsUseOnlyShortFingerprintAndDisplayMask() {
        String digest = SecretFingerprint.digest("sensitive-token");

        assertThat(SecretFingerprint.of("sensitive-token"))
            .isEqualTo("sha256:" + digest.substring(0, 16));
        assertThat(SecretFingerprint.maskedDigest(digest))
            .isEqualTo("sha256:" + digest.substring(0, 16));
    }
}
