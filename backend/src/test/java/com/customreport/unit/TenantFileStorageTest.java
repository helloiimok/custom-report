/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.unit;

import com.customreport.common.BizException;
import com.customreport.common.TenantContext;
import com.customreport.infra.storage.TenantFileStorage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TenantFileStorageTest {

    @TempDir
    Path uploadRoot;

    private TenantFileStorage storage;

    @BeforeEach
    void setUp() {
        storage = new TenantFileStorage();
        ReflectionTestUtils.setField(storage, "uploadDir", uploadRoot.toString());
    }

    @AfterEach
    void cleanup() {
        TenantContext.clear();
    }

    @Test
    void storesFilesUnderCurrentTenantDirectory() throws Exception {
        TenantContext.set(3L, "tenant-three");
        var file = new MockMultipartFile("file", "sample.XLSX", null, new byte[]{1, 2});

        Path stored = storage.store(TenantFileStorage.EXCEL_TEMPLATES, file);

        assertThat(stored).startsWith(uploadRoot.resolve("tenant/3/excel-templates"));
        assertThat(Files.readAllBytes(stored)).containsExactly(1, 2);
        assertThat(stored.getFileName().toString()).endsWith(".xlsx");
    }

    @Test
    void rejectsPathTraversalAndOtherTenantFiles() throws Exception {
        Path otherTenantFile = uploadRoot.resolve("tenant/2/print-templates/secret.xlsx");
        Files.createDirectories(otherTenantFile.getParent());
        Files.writeString(otherTenantFile, "secret");
        TenantContext.set(3L, "tenant-three");

        assertThatThrownBy(() -> storage.resolveReadable(otherTenantFile.toString()))
            .isInstanceOf(BizException.class)
            .extracting("code").isEqualTo(403);
        assertThatThrownBy(() -> storage.resolveReadable(
            uploadRoot.resolve("tenant/3/../2/print-templates/secret.xlsx").toString()))
            .isInstanceOf(BizException.class)
            .extracting("code").isEqualTo(403);
    }

    @Test
    void defaultTenantCanReadLegacyDirectoriesOnly() throws Exception {
        Path legacy = uploadRoot.resolve("print-templates/legacy.xlsx");
        Files.createDirectories(legacy.getParent());
        Files.writeString(legacy, "legacy");
        TenantContext.set(TenantContext.DEFAULT_TENANT_ID, "default");

        assertThat(storage.readAllBytes(legacy.toString())).isNotEmpty();
        assertThatThrownBy(() -> storage.resolveReadable(
            uploadRoot.resolve("private/not-a-template.xlsx").toString()))
            .isInstanceOf(BizException.class)
            .extracting("code").isEqualTo(403);
    }

    @Test
    void nonDefaultTenantCannotReadLegacyDirectory() throws Exception {
        Path legacy = uploadRoot.resolve("excel-templates/legacy.xlsx");
        Files.createDirectories(legacy.getParent());
        Files.writeString(legacy, "legacy");
        TenantContext.set(2L, "tenant-two");

        assertThatThrownBy(() -> storage.readAllBytes(legacy.toString()))
            .isInstanceOf(BizException.class)
            .extracting("code").isEqualTo(403);
    }

    @Test
    void prepareRejectsNestedFileName() {
        TenantContext.set(1L, "default");

        assertThatThrownBy(() -> storage.prepare(TenantFileStorage.PRINT_TEMPLATES, "../escape.xlsx"))
            .isInstanceOf(BizException.class);
    }

    @Test
    void rejectsFileSymlinkThatEscapesTenantRoot() throws Exception {
        Path secret = uploadRoot.resolve("outside/secret.txt");
        Files.createDirectories(secret.getParent());
        Files.writeString(secret, "secret");
        Path tenantDir = uploadRoot.resolve("tenant/3/print-templates");
        Files.createDirectories(tenantDir);
        Path link = tenantDir.resolve("linked.xlsx");
        Files.createSymbolicLink(link, secret);
        TenantContext.set(3L, "tenant-three");

        assertThatThrownBy(() -> storage.resolveReadable(link.toString()))
            .isInstanceOf(BizException.class)
            .extracting("code").isEqualTo(403);
        assertThatThrownBy(() -> storage.delete(link.toString()))
            .isInstanceOf(BizException.class)
            .extracting("code").isEqualTo(403);
        assertThat(Files.exists(secret)).isTrue();
    }

    @Test
    void rejectsDirectorySymlinkThatEscapesTenantRoot() throws Exception {
        Path outside = uploadRoot.resolve("outside-templates");
        Files.createDirectories(outside);
        Path secret = outside.resolve("secret.xlsx");
        Files.writeString(secret, "secret");
        Path tenantRoot = uploadRoot.resolve("tenant/3");
        Files.createDirectories(tenantRoot);
        Files.createSymbolicLink(tenantRoot.resolve("print-templates"), outside);
        TenantContext.set(3L, "tenant-three");

        assertThatThrownBy(() -> storage.resolveReadable(secret.toString()))
            .isInstanceOf(BizException.class)
            .extracting("code").isEqualTo(403);
        assertThatThrownBy(() -> storage.prepare(TenantFileStorage.PRINT_TEMPLATES, "new.xlsx"))
            .isInstanceOf(BizException.class)
            .extracting("code").isEqualTo(403);
    }

    @Test
    void cannotDeleteAnotherTenantsFile() throws Exception {
        Path otherTenantFile = uploadRoot.resolve("tenant/2/print-templates/secret.xlsx");
        Files.createDirectories(otherTenantFile.getParent());
        Files.writeString(otherTenantFile, "secret");
        TenantContext.set(3L, "tenant-three");

        assertThatThrownBy(() -> storage.delete(otherTenantFile.toString()))
            .isInstanceOf(BizException.class)
            .extracting("code").isEqualTo(403);
        assertThat(Files.exists(otherTenantFile)).isTrue();
    }

    @Test
    void defaultTenantCannotDeleteLegacyFile() throws Exception {
        Path legacy = uploadRoot.resolve("excel-templates/legacy.xlsx");
        Files.createDirectories(legacy.getParent());
        Files.writeString(legacy, "legacy");
        TenantContext.set(TenantContext.DEFAULT_TENANT_ID, "default");

        assertThatThrownBy(() -> storage.delete(legacy.toString()))
            .isInstanceOf(BizException.class)
            .extracting("code").isEqualTo(403);
        assertThat(Files.exists(legacy)).isTrue();
    }
}
