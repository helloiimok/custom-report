/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.dynamicdict.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.customreport.common.BizException;
import com.customreport.common.PageResult;
import com.customreport.common.RuntimeContext;
import com.customreport.module.dynamicdict.entity.DynamicDict;
import com.customreport.module.dynamicdict.mapper.DynamicDictMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import javax.sql.DataSource;
import java.net.URL;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.time.Duration;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 动态字典服务
 * - sql 模式: 执行 SQL 拿选项 (支持 ${user.xxx} / ${keyword} 占位符 + 参数化绑定)
 * - manual 模式: 取 manual_options JSON
 * - 支持树形 + 懒加载 (按 lazy_threshold 阈值)
 * - 支持 Caffeine 内存缓存 (按 dictCode + userId + 参数hash 区分)
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DynamicDictService {

    private final DynamicDictMapper dictMapper;
    private final ObjectMapper objectMapper;
    private final DataSource dataSource;
    private final com.customreport.infra.datasource.DynamicDataSourceManager dynamicDataSourceManager;

    /** 缓存: key = dictCode + "_" + userId + "_" + paramHash */
    private final Cache<String, Object> cache = Caffeine.newBuilder()
        .maximumSize(2000)
        .expireAfterWrite(Duration.ofMinutes(10))
        .build();

    /** 共享 HttpClient 实例，避免每次 API 调用都创建新实例 */
    private static final HttpClient sharedHttpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(10))
        .build();

    // ===== CRUD =====

    public PageResult<DynamicDict> page(long pageNum, long pageSize, String keyword) {
        Page<DynamicDict> page = new Page<>(pageNum, pageSize);
        LambdaQueryWrapper<DynamicDict> w = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            w.like(DynamicDict::getCode, keyword).or().like(DynamicDict::getName, keyword);
        }
        w.orderByDesc(DynamicDict::getId);
        Page<DynamicDict> result = dictMapper.selectPage(page, w);
        return new PageResult<>(result.getRecords(), result.getTotal(), pageNum, pageSize);
    }

    public DynamicDict get(Long id) {
        DynamicDict d = dictMapper.selectById(id);
        if (d == null) throw new BizException("字典不存在: " + id);
        return d;
    }

    public DynamicDict getByCode(String code) {
        DynamicDict d = dictMapper.selectOne(new LambdaQueryWrapper<DynamicDict>()
            .eq(DynamicDict::getCode, code));
        if (d == null) throw new BizException("字典编码不存在: " + code);
        return d;
    }

    public Long create(DynamicDict d) {
        validate(d);
        d.setCreatedAt(java.time.LocalDateTime.now());
        d.setUpdatedAt(java.time.LocalDateTime.now());
        if (d.getStatus() == null) d.setStatus(1);
        if (d.getCacheSeconds() == null) d.setCacheSeconds(300);
        if (d.getRemoteSearch() == null) d.setRemoteSearch(false);
        if (d.getTreeMode() == null) d.setTreeMode(false);
        if (d.getKeywordParam() == null) d.setKeywordParam("keyword");
        if (d.getLazyThreshold() == null) d.setLazyThreshold(500);
        dictMapper.insert(d);
        return d.getId();
    }

    public void update(DynamicDict d) {
        validate(d);
        d.setUpdatedAt(java.time.LocalDateTime.now());
        dictMapper.updateById(d);
        // 字典配置变更后清缓存, 避免改了 SQL/参数不生效
        cache.invalidateAll();
    }

    public void delete(Long id) {
        dictMapper.deleteById(id);
    }

    private void validate(DynamicDict d) {
        if (d.getCode() == null || d.getCode().isBlank()) throw new BizException("字典编码不能为空");
        if (d.getName() == null || d.getName().isBlank()) throw new BizException("字典名称不能为空");
        // sourceType 为空时跳过 (update 场景只改名称/备注)
        if (d.getSourceType() != null) {
            if (!"sql".equals(d.getSourceType()) && !"manual".equals(d.getSourceType()) && !"api".equals(d.getSourceType())) {
                throw new BizException("source_type 必须是 sql / manual / api");
            }
            if ("sql".equals(d.getSourceType())) {
                if (d.getDatasourceId() == null) throw new BizException("SQL 模式必须选择数据源");
                if (d.getSqlTemplate() == null || d.getSqlTemplate().isBlank()) throw new BizException("SQL 模板不能为空");
            }
            if ("api".equals(d.getSourceType())) {
                if (d.getApiUrl() == null || d.getApiUrl().isBlank()) throw new BizException("API 模式必须配置 API URL");
            }
        }
    }

    // ===== 取数 (供前端下拉调用) =====

    /**
     * 取字典的选项列表
     * @param code 字典编码
     * @param parentId 树形懒加载时传父节点ID, 根节点传 null
     * @param keyword 远程搜索关键字
     * @param context 嵌入上下文参数 (第三方投递的参数, 用于 SQL 模板渲染), 可为 null
     * @return [{value, label, ...}] 或 树形 [{value, label, children: []}]
     */
    public Object loadOptions(String code, Object parentId, String keyword, Map<String, Object> context) {
        DynamicDict d = getByCode(code);
        if (d.getStatus() == null || d.getStatus() != 1) {
            throw new BizException("字典已禁用: " + code);
        }
        // 缓存 key
        String cacheKey = buildCacheKey(d, parentId, keyword, context);
        if (d.getCacheSeconds() != null && d.getCacheSeconds() > 0) {
            Object cached = cache.getIfPresent(cacheKey);
            if (cached != null) {
                log.debug("【动态字典】缓存命中 code={} key={}", code, cacheKey);
                return cached;
            }
        }
        Object result;
        if ("manual".equals(d.getSourceType())) {
            result = loadManualOptions(d);
        } else if ("api".equals(d.getSourceType())) {
            result = loadApiOptions(d, parentId, keyword);
        } else {
            result = loadSqlOptions(d, parentId, keyword);
        }
        if (d.getCacheSeconds() != null && d.getCacheSeconds() > 0) {
            cache.put(cacheKey, result);
        }
        return result;
    }

    /** 不带 context 的重载, 保持向后兼容 */
    public Object loadOptions(String code, Object parentId, String keyword) {
        return loadOptions(code, parentId, keyword, null);
    }

    /** 手动模式: 直接返回 manual_options JSON */
    private List<Map<String, Object>> loadManualOptions(DynamicDict d) {
        if (d.getManualOptions() == null || d.getManualOptions().isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(d.getManualOptions(), new TypeReference<List<Map<String, Object>>>() {});
        } catch (Exception e) {
            throw new BizException("字典 " + d.getCode() + " manual_options JSON 解析失败: " + e.getMessage());
        }
    }

    /** SQL 模式: 渲染 SQL, 执行, 转为 List<Map> 或树形 */
    private Object loadSqlOptions(DynamicDict d, Object parentId, String keyword) {
        List<Map<String, Object>> rows = loadRawSqlRows(d, keyword);
        if (Boolean.TRUE.equals(d.getTreeMode())) {
            return buildTree(d, rows, parentId);
        }
        return rows;
    }

    /**
     * 安全创建 URI：先用 java.net.URL 解析，再用 URI 多参数构造器编码特殊字符（如 ${}）
     */
    private static URI createUriSafely(String url) {
        try {
            URL u = new URL(url);
            return new URI(u.getProtocol(), u.getUserInfo(), u.getHost(), u.getPort(),
                u.getPath(), u.getQuery(), null);
        } catch (Exception ignored) {
            return URI.create(url);
        }
    }

    /** 获取当前请求的 Authorization 头，用于转发给内部 API 调用 */
    private static String getCurrentAuthHeader() {
        try {
            ServletRequestAttributes attrs = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
            if (attrs != null) {
                return attrs.getRequest().getHeader("Authorization");
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    /** API 模式: 调用自定义端点获取数据, 支持树形懒加载 */
    private Object loadApiOptions(DynamicDict d, Object parentId, String keyword) {
        if (d.getApiUrl() == null || d.getApiUrl().isBlank()) {
            throw new BizException("API 类型字典必须配置 API URL");
        }
        RuntimeContext.set("keyword", keyword);
        String renderedUrl = RuntimeContext.render(d.getApiUrl());
        if (parentId != null) {
            renderedUrl += (renderedUrl.contains("?") ? "&" : "?") + "parentId=" + parentId;
        }

        // 解析相对路径为完整 URL
        String fullUrl;
        if (renderedUrl.startsWith("http://") || renderedUrl.startsWith("https://")) {
            fullUrl = renderedUrl;
        } else {
            String baseUrl = RuntimeContext.getString("_baseUrl");
            if (baseUrl == null) {
                throw new BizException("API URL 为相对路径但无法获取服务器基地址, 请使用完整 URL 或以 http(s):// 开头");
            }
            fullUrl = baseUrl + (renderedUrl.startsWith("/") ? "" : "/") + renderedUrl;
        }

        log.debug("【动态字典】API请求 code={} url={}", d.getCode(), fullUrl);

        // 转发当前请求的认证头，使内部 API 调用不会因无认证被拒绝
        String authHeader = getCurrentAuthHeader();

        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder()
                    .uri(createUriSafely(fullUrl))
                    .timeout(Duration.ofSeconds(30))
                    .GET();
            if (authHeader != null) {
                builder.header("Authorization", authHeader);
            }
            HttpRequest req = builder.build();
            HttpResponse<String> resp = sharedHttpClient.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() != 200) {
                throw new BizException("API 请求失败, HTTP " + resp.statusCode());
            }

            String body = resp.body();
            if (body == null || body.isBlank()) return List.of();

            // 尝试解析为 R 信封 {code, data}
            try {
                @SuppressWarnings("unchecked")
                Map<String, Object> envelope = objectMapper.readValue(body, Map.class);
                if (envelope.containsKey("code") && envelope.containsKey("data")) {
                    Object data = envelope.get("data");
                    if (data instanceof List) {
                        @SuppressWarnings("unchecked")
                        List<Map<String, Object>> list = (List<Map<String, Object>>) data;
                        return d.getTreeMode() ? buildTree(d, list, parentId) : list;
                    }
                }
            } catch (Exception ignored) {}

            // 尝试解析为 List
            try {
                @SuppressWarnings("unchecked")
                List<Map<String, Object>> list = objectMapper.readValue(body, List.class);
                return d.getTreeMode() ? buildTree(d, list, parentId) : list;
            } catch (Exception e) {
                throw new BizException("API 响应 JSON 解析失败: " + e.getMessage());
            }
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            throw new BizException("API 调用失败: " + e.getMessage());
        }
    }

    /** 执行 SQL 拿到原始行 (不做树形加工), 给 getLabelByValue 等用 */
    private List<Map<String, Object>> loadRawSqlRows(DynamicDict d, String keyword) {
        // 动态数据源: 从 RuntimeContext 取 datasourceId 覆盖配置值
        Long dsId = d.getDatasourceId();
        Object ctxDs = RuntimeContext.get("datasourceId");
        if (ctxDs != null) {
            try { dsId = Long.valueOf(ctxDs.toString()); } catch (NumberFormatException e) {
                log.warn("动态数据源参数非法: datasourceId={}", ctxDs);
            }
        }
        if (dsId == null) throw new BizException("字典 " + d.getCode() + " 未配置数据源");
        RuntimeContext.set("keyword", keyword);
        String renderedSql = RuntimeContext.render(d.getSqlTemplate());
        log.debug("【动态字典】SQL渲染 code={} sql={}", d.getCode(), renderedSql);
        return executeQuery(dsId, renderedSql);
    }

    /**
     * 取任意 value 的 label / fullPath (供嵌入页面预填场景用, 不依赖客户端展开树)
     * 树形: 返回 {value, label, fullPath}  (fullPath = "省 / 市 / 县")
     * 非树形: 返回 {value, label}
     * 找不到时返回 null
     */
    public Map<String, Object> getLabelByValue(String code, String value) {
        if (value == null || String.valueOf(value).isEmpty()) return null;
        DynamicDict d = getByCode(code);
        if (d.getStatus() == null || d.getStatus() != 1) {
            throw new BizException("字典已禁用: " + code);
        }
        String idCol = d.getTreeIdCol() == null ? "id" : d.getTreeIdCol();
        String parentCol = d.getTreeParentCol() == null ? "parent_id" : d.getTreeParentCol();
        String labelCol = d.getTreeLabelCol() == null ? "name" : d.getTreeLabelCol();
        String rootValue = d.getTreeRootValue() == null ? "0" : d.getTreeRootValue();

        // API 模式: 递归调 loadOptions 逐级查找目标值, 构建完整路径
        if ("api".equals(d.getSourceType())) {
            return getLabelByValueForApi(code, d, String.valueOf(value), idCol, labelCol);
        }

        List<Map<String, Object>> rows;
        if ("manual".equals(d.getSourceType())) {
            rows = loadManualOptions(d);
        } else {
            rows = loadRawSqlRows(d, null);
        }
        Map<String, Map<String, Object>> byId = new HashMap<>();
        for (Map<String, Object> row : rows) {
            Object k = pick(row, idCol);
            if (k != null) byId.put(String.valueOf(k), row);
        }
        Map<String, Object> target = byId.get(String.valueOf(value));
        if (target == null) return null;

        String label = String.valueOf(pick(target, labelCol));
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("value", value);
        resp.put("label", label);

        if (Boolean.TRUE.equals(d.getTreeMode())) {
            List<String> segs = new ArrayList<>();
            segs.add(label);
            Map<String, Object> cur = target;
            int maxDepth = 50;
            while (maxDepth-- > 0) {
                Object parent = pick(cur, parentCol);
                if (parent == null || String.valueOf(parent).equals(rootValue)) break;
                Map<String, Object> parentRow = byId.get(String.valueOf(parent));
                if (parentRow == null) break;
                segs.add(0, String.valueOf(pick(parentRow, labelCol)));
                cur = parentRow;
            }
            resp.put("fullPath", String.join(" / ", segs));
        }
        return resp;
    }

    /**
     * API 模式树形字典: 优先用 labelApiUrl 直接查询 (O(log N)), 否则回退到递归遍历 (O(N), 仅小树可用)
     */
    @SuppressWarnings("unchecked")
    private Map<String, Object> getLabelByValueForApi(String code, DynamicDict d, String value, String idCol, String labelCol) {
        if (d.getLabelApiUrl() != null && !d.getLabelApiUrl().isBlank()) {
            Map<String, Object> result = callLabelApi(d, value);
            if (result != null) return result;
        }
        Object rootData = loadOptions(code, null, null);
        if (!(rootData instanceof List<?>)) return null;
        List<Map<String, Object>> rootNodes = (List<Map<String, Object>>) rootData;
        List<String> path = findPathInApiTree(code, rootNodes, value, idCol, labelCol);
        if (path == null || path.isEmpty()) return null;
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("value", value);
        resp.put("label", path.get(path.size() - 1));
        resp.put("fullPath", String.join(" / ", path));
        return resp;
    }

    /** 调用 labelApiUrl 查询标签, 返回 {value, label, fullPath} 或 null */
    @SuppressWarnings("unchecked")
    private Map<String, Object> callLabelApi(DynamicDict d, String value) {
        String renderedUrl = RuntimeContext.render(d.getLabelApiUrl());
        renderedUrl += (renderedUrl.contains("?") ? "&" : "?") + "value=" + value;

        String fullUrl;
        if (renderedUrl.startsWith("http://") || renderedUrl.startsWith("https://")) {
            fullUrl = renderedUrl;
        } else {
            String baseUrl = RuntimeContext.getString("_baseUrl");
            if (baseUrl == null) {
                log.warn("【动态字典】labelApiUrl 为相对路径但无法获取 baseUrl: {}", d.getLabelApiUrl());
                return null;
            }
            fullUrl = baseUrl + (renderedUrl.startsWith("/") ? "" : "/") + renderedUrl;
        }

        log.debug("【动态字典】标签API请求 code={} url={}", d.getCode(), fullUrl);
        String authHeader = getCurrentAuthHeader();

        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder()
                    .uri(createUriSafely(fullUrl))
                    .timeout(Duration.ofSeconds(30))
                    .GET();
            if (authHeader != null) {
                builder.header("Authorization", authHeader);
            }
            HttpRequest req = builder.build();
            HttpResponse<String> resp = sharedHttpClient.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() != 200) {
                log.warn("【动态字典】标签API请求失败 HTTP {} code={}", resp.statusCode(), d.getCode());
                return null;
            }
            String body = resp.body();
            if (body == null || body.isBlank()) return null;

            Map<String, Object> envelope = objectMapper.readValue(body, Map.class);
            if (envelope.containsKey("code") && envelope.containsKey("data")) {
                Object data = envelope.get("data");
                if (data instanceof Map) {
                    return (Map<String, Object>) data;
                }
                return null;
            }
            return envelope;
        } catch (Exception e) {
            log.warn("【动态字典】标签API调用异常 code={}: {}", d.getCode(), e.getMessage());
            return null;
        }
    }

    /**
     * 在 API 模式树形数据中递归查找目标值, 返回从根到目标的完整路径
     * 已加载的 children 直接递归; hasChildren=true 但未加载的节点调 loadOptions 懒加载
     */
    @SuppressWarnings("unchecked")
    private List<String> findPathInApiTree(String code, List<Map<String, Object>> nodes, String targetValue, String idCol, String labelCol) {
        for (Map<String, Object> node : nodes) {
            String nodeValue = String.valueOf(pick(node, idCol));
            String nodeLabel = String.valueOf(pick(node, labelCol));
            if (targetValue.equals(nodeValue)) {
                List<String> path = new ArrayList<>();
                path.add(nodeLabel);
                return path;
            }
            // 已加载的 children 直接递归
            Object children = node.get("children");
            if (children instanceof List<?> childList && !childList.isEmpty()) {
                List<String> subPath = findPathInApiTree(code, (List<Map<String, Object>>) childList, targetValue, idCol, labelCol);
                if (subPath != null) {
                    subPath.add(0, nodeLabel);
                    return subPath;
                }
            }
            // hasChildren=true 但 children 未加载 → 懒加载
            Object hasChildren = node.get("hasChildren");
            boolean hasKids = Boolean.TRUE.equals(hasChildren) || "true".equals(String.valueOf(hasChildren));
            if (hasKids) {
                Object childData = loadOptions(code, nodeValue, null);
                if (childData instanceof List<?> childList && !childList.isEmpty()) {
                    List<String> subPath = findPathInApiTree(code, (List<Map<String, Object>>) childList, targetValue, idCol, labelCol);
                    if (subPath != null) {
                        subPath.add(0, nodeLabel);
                        return subPath;
                    }
                }
            }
        }
        return null;
    }

    /** 执行 SQL, 返回 List<Map<列名, 值>>。根据 datasourceId 选数据源, 为空时用主数据源 */
    private List<Map<String, Object>> executeQuery(Long datasourceId, String sql) {
        List<Map<String, Object>> result = new ArrayList<>();
        Connection conn = openConnection(datasourceId);
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setQueryTimeout(30);
            try (ResultSet rs = ps.executeQuery()) {
                ResultSetMetaData meta = rs.getMetaData();
                int colCount = meta.getColumnCount();
                while (rs.next()) {
                    Map<String, Object> row = new LinkedHashMap<>();
                    for (int i = 1; i <= colCount; i++) {
                        String label = meta.getColumnLabel(i);
                        row.put(label, rs.getObject(i));
                    }
                    result.add(row);
                }
            }
        } catch (Exception e) {
            throw new BizException("动态字典 SQL 执行失败: " + e.getMessage());
        } finally {
            try { conn.close(); } catch (Exception ignore) {}
        }
        return result;
    }

    /** 根据 datasourceId 取连接: null/0 用主数据源, 否则用连接池管理的动态数据源 */
    private Connection openConnection(Long datasourceId) {
        if (datasourceId == null || datasourceId == 0) {
            try {
                return dataSource.getConnection();
            } catch (Exception e) {
                throw new BizException("获取主数据源连接失败: " + e.getMessage());
            }
        }
        try {
            // 使用 DynamicDataSourceManager 获取 HikariCP 连接池管理的连接
            return dynamicDataSourceManager.get(datasourceId).getConnection();
        } catch (Exception e) {
            throw new BizException("连接数据源失败: " + e.getMessage());
        }
    }

    /**
     * 构建树形 (树形字典的懒加载判断也在这里)
     * parentId=null: 返回根节点 (parent_id = root_value)
     * parentId!=null: 返回指定父节点下的子节点
     */
    private Object buildTree(DynamicDict d, List<Map<String, Object>> rows, Object parentId) {
        String idCol = d.getTreeIdCol() == null ? "id" : d.getTreeIdCol();
        String parentCol = d.getTreeParentCol() == null ? "parent_id" : d.getTreeParentCol();
        String labelCol = d.getTreeLabelCol() == null ? "name" : d.getTreeLabelCol();
        String rootValue = d.getTreeRootValue() == null ? "0" : d.getTreeRootValue();

        // 第一次加载 (parentId=null) 且结果数 > 阈值 → 转懒加载模式: 只返回根节点
        if (parentId == null && d.getLazyThreshold() != null && d.getLazyThreshold() > 0
            && rows.size() > d.getLazyThreshold()) {
            log.info("【动态字典】数据量 {} > 阈值 {}, 切换懒加载 code={}", rows.size(), d.getLazyThreshold(), d.getCode());
            return rows.stream()
                .filter(r -> isRoot(r, parentCol, rootValue))
                .map(r -> toTreeNode(r, idCol, labelCol, true))
                .collect(Collectors.toList());
        }
        // 全量加载: 构建完整树
        if (parentId == null) {
            // 只保留根节点, 子节点嵌套进去
            List<Map<String, Object>> roots = rows.stream()
                .filter(r -> isRoot(r, parentCol, rootValue))
                .collect(Collectors.toList());
            return roots.stream().map(r -> {
                Map<String, Object> node = toTreeNode(r, idCol, labelCol, false);
                List<Map<String, Object>> children = buildChildren(d, rows, pick(r, idCol), idCol, parentCol, labelCol);
                if (!children.isEmpty()) node.put("children", children);
                return node;
            }).collect(Collectors.toList());
        }
        // 懒加载模式下, parentId!=null: 返回该父节点下的直接子节点
        return rows.stream()
            .filter(r -> String.valueOf(parentId).equals(String.valueOf(pick(r, parentCol))))
            .map(r -> toTreeNode(r, idCol, labelCol, true))
            .collect(Collectors.toList());
    }

    private List<Map<String, Object>> buildChildren(DynamicDict d, List<Map<String, Object>> rows,
        Object parentId, String idCol, String parentCol, String labelCol) {
        return rows.stream()
            .filter(r -> String.valueOf(parentId).equals(String.valueOf(pick(r, parentCol))))
            .map(r -> {
                Map<String, Object> node = toTreeNode(r, idCol, labelCol, false);
                List<Map<String, Object>> children = buildChildren(d, rows, pick(r, idCol), idCol, parentCol, labelCol);
                if (!children.isEmpty()) node.put("children", children);
                return node;
            })
            .collect(Collectors.toList());
    }

    private boolean isRoot(Map<String, Object> row, String parentCol, String rootValue) {
        Object p = pick(row, parentCol);
        if (p == null) return true;
        if ("null".equalsIgnoreCase(rootValue)) return p == null;
        return rootValue.equals(String.valueOf(p));
    }

    private Map<String, Object> toTreeNode(Map<String, Object> row, String idCol, String labelCol, boolean hasChildren) {
        Map<String, Object> node = new LinkedHashMap<>();
        node.put("value", pick(row, idCol));
        node.put("label", pick(row, labelCol));
        // 保留原 row 的其他字段
        for (Map.Entry<String, Object> e : row.entrySet()) {
            if (!e.getKey().equalsIgnoreCase(idCol) && !e.getKey().equalsIgnoreCase(labelCol)) {
                node.put(e.getKey(), e.getValue());
            }
        }
        if (hasChildren) node.put("hasChildren", true);
        return node;
    }

    /**
     * 大小写不敏感地查找 row 中指定 key 的值
     * (Oracle 默认大写列名, PostgreSQL/MySQL 小写或保留原大小写)
     */
    private static Object pick(Map<String, Object> row, String key) {
        if (row == null || key == null) return null;
        Object v = row.get(key);
        if (v != null) return v;
        String lower = key.toLowerCase();
        for (Map.Entry<String, Object> e : row.entrySet()) {
            if (e.getKey() != null && e.getKey().toLowerCase().equals(lower)) {
                return e.getValue();
            }
        }
        return null;
    }

    private String buildCacheKey(DynamicDict d, Object parentId, String keyword, Map<String, Object> context) {
        Long userId = RuntimeContext.get("user.id") == null ? 0L : (Long) RuntimeContext.get("user.id");
        int paramHash = Objects.hash(d.getId(), parentId, keyword, context);
        return d.getCode() + "_" + userId + "_" + paramHash;
    }
}