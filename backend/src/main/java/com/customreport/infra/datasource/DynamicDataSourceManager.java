/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.infra.datasource;

import com.customreport.common.BizException;
import com.customreport.common.CryptoUtil;
import com.customreport.common.contract.DatasourceRuntimeStore;
import com.customreport.common.contract.DatasourceRuntimeStore.DatasourceRuntimeDescriptor;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

@Slf4j
@Component
@RequiredArgsConstructor
public class DynamicDataSourceManager {

    private final DatasourceRuntimeStore store;
    private final CryptoUtil crypto;

    /** 数据源连接池缓存 */
    private final ConcurrentMap<Long, HikariDataSource> cache = new ConcurrentHashMap<>();

    /** 最近访问时间戳（毫秒） */
    private final ConcurrentMap<Long, Long> lastAccessMap = new ConcurrentHashMap<>();

    /** 空闲数据源自动清理阈值（毫秒），默认 30 分钟 */
    @Value("${datasource.idle-evict-ms:1800000}")
    private long idleEvictMs;

    public HikariDataSource get(Long id) {
        HikariDataSource ds = cache.get(id);
        if (ds != null && !ds.isClosed()) {
            lastAccessMap.put(id, System.currentTimeMillis());
            return ds;
        }
        // 池已关闭：cache.computeIfAbsent 在 key 仍存在时不会触发 create()，
        // 必须先移除已关闭的旧引用，否则会返回已关闭的池导致 getConnection() 失败
        if (ds != null) {
            cache.remove(id, ds);
        }
        // 池已关闭或不存在，重新创建
        HikariDataSource newDs = cache.computeIfAbsent(id, this::create);
        lastAccessMap.put(id, System.currentTimeMillis());
        return newDs;
    }

    private HikariDataSource create(Long id) {
        DatasourceRuntimeDescriptor entity = store.findRuntime(id);
        if (entity == null) throw new BizException("数据源不存在: " + id);
        if (entity.status() != null && entity.status() != 1) {
            throw new BizException("数据源已禁用: " + entity.name());
        }
        String pwd = crypto.decrypt(entity.passwordEnc());
        if (pwd == null) {
            throw new BizException(409,
                "数据源「" + entity.name() + "」密码无法解密，请由管理员重新录入",
                Map.of(
                    "datasourceId", id,
                    "credentialStatus", "REENTER_REQUIRED",
                    "action", "REENCRYPT_CREDENTIAL"));
        }

        HikariConfig cfg = new HikariConfig();
        cfg.setJdbcUrl(entity.jdbcUrl());
        cfg.setUsername(entity.username());
        cfg.setPassword(pwd);
        cfg.setDriverClassName(entity.driverClass());
        cfg.setMaximumPoolSize(entity.maxPoolSize() != null ? entity.maxPoolSize() : 10);
        cfg.setMinimumIdle(0);               // 空闲时全部释放，配合 idle-evict 清理
        cfg.setIdleTimeout(120_000);         // 连接空闲 2 分钟即回收到池中
        cfg.setConnectionTimeout(5000);
        cfg.setMaxLifetime(30 * 60_000L);    // 连接最大存活 30 分钟
        cfg.setPoolName("DS-" + id);
        log.info("创建数据源连接池: id={}, name={}, jdbc={}", id, entity.name(), entity.jdbcUrl());
        return new HikariDataSource(cfg);
    }

    public void evict(Long id) {
        HikariDataSource ds = cache.remove(id);
        lastAccessMap.remove(id);
        if (ds != null) {
            ds.close();
            log.info("关闭数据源连接池: id={}", id);
        }
    }

    /** 定时清理空闲数据源（默认每 5 分钟执行一次） */
    @Scheduled(fixedRateString = "${datasource.idle-evict-interval-ms:300000}")
    public void evictIdle() {
        long now = System.currentTimeMillis();
        int count = 0;
        Iterator<Map.Entry<Long, Long>> it = lastAccessMap.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Long, Long> e = it.next();
            long idleMs = now - e.getValue();
            if (idleMs >= idleEvictMs) {
                Long id = e.getKey();
                HikariDataSource ds = cache.remove(id);
                if (ds != null) {
                    ds.close();
                    count++;
                    log.info("【空闲清理】数据源 id={} 已闲置 {} 分钟，连接池已关闭", id, idleMs / 60000);
                }
                it.remove();
            }
        }
        if (count > 0) {
            log.info("【空闲清理】本次关闭 {} 个空闲数据源连接池", count);
        }
    }

    @PreDestroy
    public void evictAll() {
        log.info("应用关闭，关闭所有动态数据源连接池...");
        cache.values().forEach(ds -> {
            try {
                ds.close();
            } catch (Exception e) {
                log.error("关闭数据源失败", e);
            }
        });
        cache.clear();
        lastAccessMap.clear();
        log.info("所有动态数据源连接池已关闭");
    }
}
