/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.security;

import com.customreport.common.BizException;
import com.customreport.common.CryptoUtil;
import com.customreport.common.contract.SecretRotationStore;
import com.customreport.common.contract.SecretRotationStore.EncryptedValue;
import com.customreport.common.contract.DatasourceRuntimeStore;
import com.customreport.common.contract.DatasourceRuntimeStore.DatasourceRuntimeDescriptor;
import com.customreport.infra.datasource.DynamicDataSourceManager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Connection;
import java.sql.DriverManager;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 加密数据的一次性轮换。
 *
 * <p>先完成全量解密和数据源连接预检，再在单个事务中重写密文。任何预检失败都不会
 * 修改数据库；任何写入失败都会回滚本次事务。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EncryptionRotationService {

    private final CryptoUtil crypto;
    private final DatasourceRuntimeStore datasourceStore;
    private final SecretRotationStore.IntegrationApps integrationSecrets;
    private final SecretRotationStore.AiModels aiSecrets;
    private final DynamicDataSourceManager dynamicDataSourceManager;

    public Map<String, Object> status() {
        List<DatasourceRuntimeDescriptor> datasources = datasourceStore.findAllForRotation();
        List<EncryptedValue> integrationApps = integrationSecrets.readAll();
        List<EncryptedValue> aiConfigs = aiSecrets.readAll();

        List<Map<String, Object>> datasourceItems = datasources.stream()
            .map(item -> encryptedItem(
                item.id(), null, item.name(), item.passwordEnc()))
            .toList();
        List<Map<String, Object>> integrationItems = encryptedItems(integrationApps);
        List<Map<String, Object>> aiItems = encryptedItems(aiConfigs);

        int datasourcePending = countPending(datasourceItems);
        int integrationPending = countPending(integrationItems);
        int aiPending = countPending(aiItems);
        int datasourceUnreadable = countUnreadable(datasourceItems);
        int integrationUnreadable = countUnreadable(integrationItems);
        int aiUnreadable = countUnreadable(aiItems);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("activeKeyId", crypto.activeKeyId());
        result.put("datasourceCount", datasources.size());
        result.put("datasourcePending", datasourcePending);
        result.put("datasourceUnreadable", datasourceUnreadable);
        result.put("integrationAppCount", integrationApps.size());
        result.put("integrationAppPending", integrationPending);
        result.put("integrationAppUnreadable", integrationUnreadable);
        result.put("aiModelCount", aiConfigs.size());
        result.put("aiModelPending", aiPending);
        result.put("aiModelUnreadable", aiUnreadable);
        result.put("rotationRequired",
            datasourcePending + integrationPending + aiPending > 0);
        result.put("rotationBlocked",
            datasourceUnreadable + integrationUnreadable + aiUnreadable > 0);
        result.put("datasources", datasourceItems);
        result.put("integrationApps", integrationItems);
        result.put("aiModels", aiItems);
        return result;
    }

    @Transactional
    public Map<String, Object> rotate() {
        // 必须在任何写入前完成全部解密和真实数据源连接预检。
        List<DatasourceRuntimeDescriptor> datasources = datasourceStore.findAllForRotation();
        List<EncryptedValue> integrationApps = integrationSecrets.readAll();
        List<EncryptedValue> aiConfigs = aiSecrets.readAll();

        List<PreparedDatasource> preparedDatasources = new ArrayList<>();
        for (DatasourceRuntimeDescriptor datasource : datasources) {
            String password = requireDecrypt(
                "datasource.password_enc", datasource.passwordEnc(), datasource.id());
            preparedDatasources.add(new PreparedDatasource(datasource, password));
        }
        List<PreparedSecret> preparedIntegrationApps = prepareSecrets(integrationApps, "integration_app.app_secret_enc");
        List<PreparedSecret> preparedAiConfigs = prepareSecrets(aiConfigs, "ai_model_config.api_key_enc");

        for (PreparedDatasource prepared : preparedDatasources) {
            // 禁用数据源仍需迁移密文，但不能因当前网络不可达阻断部署级轮换。
            if (Integer.valueOf(1).equals(prepared.datasource().status())) {
                testConnection(prepared.datasource(), prepared.password());
            }
        }

        for (PreparedDatasource prepared : preparedDatasources) {
            if (prepared.password() != null) {
                datasourceStore.updatePasswordForRotation(
                    prepared.datasource().id(), crypto.encrypt(prepared.password()));
            }
        }
        updateSecrets(integrationSecrets, preparedIntegrationApps);
        updateSecrets(aiSecrets, preparedAiConfigs);

        for (DatasourceRuntimeDescriptor datasource : datasources) {
            dynamicDataSourceManager.evict(datasource.id());
        }

        Map<String, Object> summary = Map.of(
            "datasourceCount", datasources.size(),
            "integrationAppCount", integrationApps.size(),
            "aiModelCount", aiConfigs.size()
        );
        log.info("加密数据轮换完成: activeKeyId={}, datasource={}, integrationApp={}, aiModel={}",
            crypto.activeKeyId(), datasources.size(), integrationApps.size(),
            summary.get("aiModelCount"));
        return summary;
    }

    private List<Map<String, Object>> encryptedItems(List<EncryptedValue> items) {
        return items.stream()
            .map(item -> encryptedItem(item.id(), item.tenantId(), item.name(), item.ciphertext()))
            .toList();
    }

    private List<PreparedSecret> prepareSecrets(List<EncryptedValue> items, String field) {
        return items.stream()
            .map(item -> new PreparedSecret(item.id(), requireDecrypt(field, item.ciphertext(), item.id())))
            .toList();
    }

    private void updateSecrets(SecretRotationStore store, List<PreparedSecret> items) {
        for (PreparedSecret item : items) {
            if (item.plaintext() != null) {
                store.update(item.id(), crypto.encrypt(item.plaintext()));
            }
        }
    }

    private String requireDecrypt(String field, String encrypted, Long recordId) {
        if (encrypted == null || encrypted.isBlank()) return null;
        String plain = crypto.decrypt(encrypted);
        if (plain == null) {
            log.error("加密数据预检失败: tableField={}, recordId={}", field, recordId);
            throw new BizException(409,
                "加密数据预检失败，未执行任何轮换。请检查密钥配置和记录: "
                    + field + "#" + recordId);
        }
        return plain;
    }

    private void testConnection(DatasourceRuntimeDescriptor datasource, String password) {
        try (Connection connection = DriverManager.getConnection(
                datasource.jdbcUrl(), datasource.username(), password)) {
            if (!connection.isValid(5)) {
                throw new IllegalStateException("连接校验未通过");
            }
        } catch (Exception e) {
            log.error("数据源轮换预检失败: datasourceId={}, dbType={}",
                datasource.id(), datasource.dbType());
            throw new BizException(409,
                "数据源连接预检失败，未执行任何轮换: datasource#" + datasource.id());
        }
    }

    private Map<String, Object> encryptedItem(Long id, Long tenantId, String name,
                                               String encrypted) {
        boolean present = encrypted != null && !encrypted.isBlank();
        boolean readable = !present || crypto.canDecrypt(encrypted);
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("id", id);
        if (tenantId != null) item.put("tenantId", tenantId);
        item.put("name", name);
        item.put("present", present);
        item.put("decryptable", readable);
        item.put("rotationPending", present && crypto.needsRotation(encrypted));
        return item;
    }

    private int countPending(List<Map<String, Object>> items) {
        return (int) items.stream()
            .filter(item -> Boolean.TRUE.equals(item.get("rotationPending")))
            .count();
    }

    private int countUnreadable(List<Map<String, Object>> items) {
        return (int) items.stream()
            .filter(item -> !Boolean.TRUE.equals(item.get("decryptable")))
            .count();
    }

    private record PreparedDatasource(DatasourceRuntimeDescriptor datasource, String password) {
    }

    private record PreparedSecret(Long id, String plaintext) {
    }
}
