/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.common;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * Produces a stable, non-reversible identifier for secrets written to logs or audit records.
 */
public final class SecretFingerprint {

    private SecretFingerprint() {
    }

    public static String of(String secret) {
        String digest = sha256Hex(secret);
        return digest == null ? null : "sha256:" + digest.substring(0, 16);
    }

    /**
     * Full 64-character SHA-256 hex digest for secret-at-rest indexes.
     * Never write the raw secret or a truncated fingerprint to those indexes.
     */
    public static String digest(String secret) {
        return sha256Hex(secret);
    }

    /**
     * Display-only masked fingerprint for historical token metadata.
     */
    public static String maskedDigest(String digest) {
        return digest == null || digest.isBlank() ? null : "sha256:" + digest.substring(0, 16);
    }

    private static String sha256Hex(String secret) {
        if (secret == null || secret.isBlank()) {
            return null;
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest(secret.getBytes(StandardCharsets.UTF_8));
            StringBuilder value = new StringBuilder(64);
            for (byte b : digest) {
                value.append(String.format("%02x", b & 0xff));
            }
            return value.toString();
        } catch (Exception e) {
            throw new IllegalStateException("无法生成秘密指纹", e);
        }
    }
}
