/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.infra.storage;

import com.customreport.common.BizException;
import com.customreport.common.TenantContext;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Tenant-scoped storage for uploaded report files.
 *
 * <p>The default tenant may still read files from the legacy global category
 * directories. New files always use {@code tenant/{tenantId}/{category}}.</p>
 */
@Component
public class TenantFileStorage {

    public static final String EXCEL_TEMPLATES = "excel-templates";
    public static final String PRINT_TEMPLATES = "print-templates";
    public static final String DESIGNER_TEMPLATES = "designer-templates";
    public static final String SCREEN_ASSETS = "screen-assets";

    private static final List<String> LEGACY_CATEGORIES =
        List.of(EXCEL_TEMPLATES, PRINT_TEMPLATES, DESIGNER_TEMPLATES);
    private static final Pattern SAFE_CATEGORY = Pattern.compile("[a-z0-9][a-z0-9-]{0,63}");
    private static final Pattern SAFE_EXTENSION = Pattern.compile("\\.[a-z0-9]{1,10}");

    @Value("${app.upload.dir:./uploads}")
    private String uploadDir;

    public Path store(String category, MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new BizException(400, "上传文件不能为空");
        }
        String originalName = file.getOriginalFilename();
        String extension = extensionOf(originalName);
        Path target = newTarget(category, UUID.randomUUID() + extension);
        try (InputStream input = file.getInputStream();
             OutputStream output = Files.newOutputStream(
                 target, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
            input.transferTo(output);
        }
        return target;
    }

    /**
     * Creates a deterministic target for generated demo files within the
     * current tenant. The returned path is safe to write directly.
     */
    public Path prepare(String category, String fileName) throws IOException {
        validateFileName(fileName);
        return newTarget(category, fileName);
    }

    public Path resolveReadable(String filePath) {
        return authorizedPath(filePath, true);
    }

    public InputStream openInputStream(String filePath) throws IOException {
        return Files.newInputStream(resolveReadable(filePath));
    }

    public byte[] readAllBytes(String filePath) throws IOException {
        return Files.readAllBytes(resolveReadable(filePath));
    }

    public void delete(String filePath) {
        if (filePath == null || filePath.isBlank()) return;
        Path path = authorizedForDelete(filePath);
        try {
            Files.deleteIfExists(path);
        } catch (IOException e) {
            throw new BizException(500, "删除模板文件失败: " + e.getMessage());
        }
    }

    public Path tenantRoot() {
        Path root = uploadRoot()
            .resolve("tenant")
            .resolve(String.valueOf(TenantContext.requireTenantId()))
            .toAbsolutePath()
            .normalize();
        createDirectories(root);
        try {
            return root.toRealPath();
        } catch (IOException e) {
            throw new BizException(500, "无法解析租户文件目录: " + e.getMessage());
        }
    }

    private Path newTarget(String category, String fileName) throws IOException {
        validateCategory(category);
        Path root = tenantRoot();
        Path categoryDir = root.resolve(category).normalize();
        assertWithin(categoryDir, root);
        if (Files.isSymbolicLink(categoryDir)) {
            throw new BizException(403, "拒绝使用符号链接文件目录");
        }
        Files.createDirectories(categoryDir);
        Path realCategoryDir = categoryDir.toRealPath();
        assertWithin(realCategoryDir, root);
        Path target = categoryDir.resolve(fileName).normalize();
        assertWithin(target, root);
        if (Files.isSymbolicLink(target)) {
            throw new BizException(403, "拒绝写入符号链接文件");
        }
        if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)
                && !Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS)) {
            throw new BizException(403, "目标路径不是普通文件");
        }
        return target;
    }

    private Path authorizedPath(String filePath, boolean requireExisting) {
        Path candidate = parsePath(filePath);
        Path root = tenantRoot();
        boolean tenantPath = isWithin(candidate, root);
        boolean legacyPath = !tenantPath && isDefaultTenant() && isWithinLegacy(candidate);
        if (!tenantPath && !legacyPath) {
            throw new BizException(403, "拒绝访问当前租户范围外的文件");
        }
        if (Files.isSymbolicLink(candidate)) {
            throw new BizException(403, "拒绝访问符号链接文件");
        }
        if (requireExisting && !Files.isRegularFile(candidate, LinkOption.NOFOLLOW_LINKS)) {
            throw new BizException(404, "模板文件不存在");
        }
        if (requireExisting) {
            Path realCandidate = realPath(candidate, 404, "模板文件不存在");
            boolean authorized = isWithin(realCandidate, root);
            if (!authorized && legacyPath) {
                authorized = isWithinLegacy(realCandidate);
            }
            if (!authorized) {
                throw new BizException(403, "拒绝访问当前租户范围外的文件");
            }
            return realCandidate;
        }
        assertExistingParentWithin(candidate, root);
        return candidate;
    }

    private Path authorizedForDelete(String filePath) {
        Path candidate = parsePath(filePath);
        Path root = tenantRoot();
        if (!isWithin(candidate, root)) {
            throw new BizException(403, "拒绝删除当前租户范围外的文件");
        }
        if (Files.isSymbolicLink(candidate)) {
            throw new BizException(403, "拒绝删除符号链接文件");
        }
        if (Files.exists(candidate, LinkOption.NOFOLLOW_LINKS)) {
            Path realCandidate = realPath(candidate, 404, "模板文件不存在");
            if (!isWithin(realCandidate, root)) {
                throw new BizException(403, "拒绝删除当前租户范围外的文件");
            }
        }
        assertExistingParentWithin(candidate, root);
        return candidate;
    }

    private Path parsePath(String filePath) {
        if (filePath == null || filePath.isBlank()) {
            throw new BizException(400, "文件路径不能为空");
        }
        try {
            return Paths.get(filePath).toAbsolutePath().normalize();
        } catch (InvalidPathException e) {
            throw new BizException(403, "非法文件路径");
        }
    }

    private void assertExistingParentWithin(Path candidate, Path root) {
        Path parent = candidate.getParent();
        while (parent != null && !Files.exists(parent, LinkOption.NOFOLLOW_LINKS)) {
            parent = parent.getParent();
        }
        if (parent == null) {
            throw new BizException(403, "拒绝访问当前租户范围外的文件");
        }
        Path realParent = realPath(parent, 403, "拒绝访问当前租户范围外的文件");
        if (!isWithin(realParent, root)) {
            throw new BizException(403, "拒绝访问当前租户范围外的文件");
        }
    }

    private Path realPath(Path path, int code, String message) {
        try {
            return path.toRealPath();
        } catch (IOException e) {
            throw new BizException(code, message);
        }
    }

    private boolean isWithin(Path candidate, Path root) {
        return candidate.toAbsolutePath().normalize().startsWith(root.toAbsolutePath().normalize());
    }

    private List<Path> legacyRoots() {
        Path root = uploadRoot();
        return LEGACY_CATEGORIES.stream()
            .map(category -> root.resolve(category).toAbsolutePath().normalize())
            .filter(Files::exists)
            .map(path -> realPath(path, 403, "历史模板目录不可访问"))
            .toList();
    }

    private boolean isWithinLegacy(Path candidate) {
        return legacyRoots().stream().anyMatch(root -> isWithin(candidate, root));
    }

    private boolean isDefaultTenant() {
        return TenantContext.requireTenantId() == TenantContext.DEFAULT_TENANT_ID;
    }

    private Path uploadRoot() {
        return Paths.get(uploadDir).toAbsolutePath().normalize();
    }

    private void createDirectories(Path path) {
        try {
            Files.createDirectories(path);
        } catch (IOException e) {
            throw new BizException(500, "无法创建租户文件目录: " + e.getMessage());
        }
    }

    private void assertWithin(Path candidate, Path root) {
        if (!isWithin(candidate, root)) {
            throw new BizException(403, "拒绝访问当前租户范围外的文件");
        }
    }

    private void validateCategory(String category) {
        if (category == null || !SAFE_CATEGORY.matcher(category).matches()) {
            throw new BizException(400, "非法文件分类");
        }
    }

    private void validateFileName(String fileName) {
        if (fileName == null || fileName.isBlank()
                || !fileName.equals(Paths.get(fileName).getFileName().toString())
                || ".".equals(fileName) || "..".equals(fileName)) {
            throw new BizException(400, "非法文件名");
        }
    }

    private String extensionOf(String originalName) {
        if (originalName == null) return "";
        int dot = originalName.lastIndexOf('.');
        if (dot < 0) return "";
        String extension = originalName.substring(dot).toLowerCase(Locale.ROOT);
        return SAFE_EXTENSION.matcher(extension).matches() ? extension : "";
    }
}
