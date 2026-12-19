/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.datasource;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.customreport.common.BizException;
import com.customreport.common.CryptoUtil;
import com.customreport.common.PageResult;
import com.customreport.common.TenantContext;
import com.customreport.common.contract.ResourceCreationQuota;
import com.customreport.module.datasource.dto.DatasourceRequest;
import com.customreport.module.datasource.dto.DatasourceOptionVO;
import com.customreport.module.datasource.dto.DatasourceReferenceVO;
import com.customreport.module.datasource.dto.DatasourceVO;
import com.customreport.infra.datasource.DynamicDataSourceManager;
import com.customreport.module.datasource.entity.Datasource;
import com.customreport.module.datasource.mapper.DatasourceMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Connection;
import java.sql.DriverManager;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class DatasourceService {

    public static final String CREDENTIAL_READY = "READY";
    public static final String CREDENTIAL_REENTER_REQUIRED = "REENTER_REQUIRED";

    private final DatasourceMapper mapper;
    private final CryptoUtil crypto;
    private final DynamicDataSourceManager dynamicDataSourceManager;
    private final ResourceCreationQuota tenantQuotaService;
    private final JdbcTemplate jdbcTemplate;

    public PageResult<DatasourceVO> page(long pageNum, long pageSize, String keyword) {
        Page<Datasource> page = new Page<>(pageNum, pageSize);
        LambdaQueryWrapper<Datasource> w = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            w.like(Datasource::getName, keyword);
        }
        w.orderByDesc(Datasource::getId);
        Page<Datasource> result = mapper.selectPage(page, w);
        List<DatasourceVO> vos = result.getRecords().stream().map(this::toVO).collect(Collectors.toList());
        return new PageResult<>(vos, result.getTotal(), pageNum, pageSize);
    }

    public List<DatasourceOptionVO> listAll() {
        return mapper.selectList(null).stream().map(this::toOptionVO).collect(Collectors.toList());
    }

    public DatasourceVO get(Long id) {
        Datasource d = mapper.selectById(id);
        if (d == null) throw new BizException("数据源不存在: " + id);
        return toVO(d);
    }

    @Transactional
    public Long create(DatasourceRequest req) {
        tenantQuotaService.assertCanAddDatasource();
        Datasource d = new Datasource();
        BeanUtils.copyProperties(req, d, "password", "id");
        d.setPasswordEnc(crypto.encrypt(req.getPassword()));
        if (d.getDriverClass() == null || d.getDriverClass().isBlank()) {
            d.setDriverClass(defaultDriver(d.getDbType()));
        }
        d.setCreatedAt(LocalDateTime.now());
        d.setUpdatedAt(LocalDateTime.now());
        mapper.insert(d);
        return d.getId();
    }

    @Transactional
    public void update(DatasourceRequest req) {
        if (req.getId() == null) throw new BizException("id 不能为空");
        Datasource d = mapper.selectById(req.getId());
        if (d == null) throw new BizException("数据源不存在");
        BeanUtils.copyProperties(req, d, "password", "id", "passwordEnc", "createdAt");
        if (req.getPassword() != null && !req.getPassword().isBlank()) {
            d.setPasswordEnc(crypto.encrypt(req.getPassword()));
        }
        d.setUpdatedAt(LocalDateTime.now());
        mapper.updateById(d);
        // 配置变更后，立即关闭旧连接池，下次访问时按新配置重建
        dynamicDataSourceManager.evict(req.getId());
        log.info("数据源 id={} 配置已更新，旧连接池已清理", req.getId());
    }

    @Transactional
    public void delete(Long id) {
        Datasource datasource = mapper.selectById(id);
        if (datasource == null) throw new BizException(404, "数据源不存在");
        DatasourceReferenceVO refs = references(id);
        if (refs.getTotal() > 0) {
            throw new BizException(409,
                "数据源被 " + refs.getDatasetCount() + " 个数据集、" + refs.getReportCount()
                    + " 个报表引用，无法删除；可先迁移到其他数据源",
                Map.of("references", refs));
        }
        mapper.deleteById(id);
        // 删除后立即关闭连接池，避免资源泄漏与连接复用旧配置
        dynamicDataSourceManager.evict(id);
        log.info("数据源 id={} 已删除，连接池已清理", id);
    }

    /** 统计数据源被数据集、报表、动态字典引用的情况。 */
    public DatasourceReferenceVO references(Long id) {
        long tenantId = TenantContext.requireTenantId();
        DatasourceReferenceVO vo = new DatasourceReferenceVO();
        vo.setDatasourceId(id);
        vo.setDatasets(jdbcTemplate.query(
            "SELECT id, name, code FROM report_dataset WHERE datasource_id = ? AND tenant_id = ? ORDER BY id",
            (rs, i) -> new DatasourceReferenceVO.Item(rs.getLong("id"), rs.getString("name"), rs.getString("code")),
            id, tenantId));
        vo.setReports(jdbcTemplate.query(
            "SELECT id, name, code FROM report_definition WHERE datasource_id = ? AND tenant_id = ? ORDER BY id",
            (rs, i) -> new DatasourceReferenceVO.Item(rs.getLong("id"), rs.getString("name"), rs.getString("code")),
            id, tenantId));
        vo.setDicts(jdbcTemplate.query(
            "SELECT id, name, code FROM dynamic_dict WHERE datasource_id = ? AND tenant_id = ? ORDER BY id",
            (rs, i) -> new DatasourceReferenceVO.Item(rs.getLong("id"), rs.getString("name"), rs.getString("code")),
            id, tenantId));
        vo.setDatasetCount(vo.getDatasets().size());
        vo.setReportCount(vo.getReports().size());
        vo.setDictCount(vo.getDicts().size());
        return vo;
    }

    /**
     * 将数据集、报表、动态字典迁移到目标数据源后删除源数据源。
     * 默认要求两者 JDBC URL 一致；不同地址必须显式 force=true。
     */
    @Transactional
    public Map<String, Object> migrateAndDelete(Long sourceId, Long targetId, boolean force) {
        if (sourceId == null || targetId == null) throw new BizException("数据源 ID 不能为空");
        if (sourceId.equals(targetId)) throw new BizException("源数据源和目标数据源不能相同");
        Datasource source = mapper.selectById(sourceId);
        Datasource target = mapper.selectById(targetId);
        if (source == null) throw new BizException(404, "源数据源不存在");
        if (target == null) throw new BizException(404, "目标数据源不存在");
        if (!force && !Objects.equals(source.getJdbcUrl(), target.getJdbcUrl())) {
            throw new BizException(409, "源数据源与目标数据源的连接地址不同，确认迁移请传 force=true");
        }
        long tenantId = TenantContext.requireTenantId();
        int datasets = jdbcTemplate.update(
            "UPDATE report_dataset SET datasource_id = ? WHERE datasource_id = ? AND tenant_id = ?",
            targetId, sourceId, tenantId);
        int reports = jdbcTemplate.update(
            "UPDATE report_definition SET datasource_id = ? WHERE datasource_id = ? AND tenant_id = ?",
            targetId, sourceId, tenantId);
        int dicts = jdbcTemplate.update(
            "UPDATE dynamic_dict SET datasource_id = ? WHERE datasource_id = ? AND tenant_id = ?",
            targetId, sourceId, tenantId);
        mapper.deleteById(sourceId);
        dynamicDataSourceManager.evict(sourceId);
        log.info("数据源 id={} 引用已迁移到 id={}（数据集 {}、报表 {}、字典 {}），源数据源已删除",
            sourceId, targetId, datasets, reports, dicts);
        return Map.of("datasets", datasets, "reports", reports, "dicts", dicts);
    }

    public boolean testConnection(Long id) {
        Datasource d = mapper.selectById(id);
        if (d == null) throw new BizException("数据源不存在");
        String password = crypto.decrypt(d.getPasswordEnc());
        if (password == null) {
            throw new BizException(409,
                "数据源密码无法解密，请由管理员重新录入密码",
                Map.of(
                    "datasourceId", id,
                    "credentialStatus", CREDENTIAL_REENTER_REQUIRED,
                    "action", "REENCRYPT_CREDENTIAL"));
        }
        return testConnectionInternal(d, password);
    }

    public boolean testConnection(DatasourceRequest req) {
        Datasource d = new Datasource();
        BeanUtils.copyProperties(req, d, "password");
        return testConnectionInternal(d, req.getPassword());
    }

    private boolean testConnectionInternal(Datasource d, String password) {
        String actualPassword = password == null ? "" : password;
        try (Connection c = DriverManager.getConnection(
                d.getJdbcUrl(), d.getUsername(), actualPassword)) {
            return c.isValid(5);
        } catch (Exception e) {
            throw new BizException("连接失败: " + e.getMessage());
        }
    }

    private DatasourceVO toVO(Datasource d) {
        DatasourceVO v = new DatasourceVO();
        BeanUtils.copyProperties(d, v);
        v.setCredentialStatus(credentialStatus(d.getPasswordEnc()));
        return v;
    }

    private DatasourceOptionVO toOptionVO(Datasource d) {
        DatasourceOptionVO v = new DatasourceOptionVO();
        BeanUtils.copyProperties(d, v);
        return v;
    }

    private String credentialStatus(String encryptedPassword) {
        return crypto.canDecrypt(encryptedPassword)
            ? CREDENTIAL_READY
            : CREDENTIAL_REENTER_REQUIRED;
    }

    private String defaultDriver(String dbType) {
        return switch (dbType) {
            case "mysql" -> "com.mysql.cj.jdbc.Driver";
            case "postgresql" -> "org.postgresql.Driver";
            case "oracle" -> "oracle.jdbc.OracleDriver";
            default -> null;
        };
    }
}
