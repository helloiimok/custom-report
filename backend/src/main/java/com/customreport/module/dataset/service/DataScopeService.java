/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.dataset.service;

import com.customreport.common.BizException;
import com.customreport.infra.exec.ExecutionResult;
import com.customreport.infra.exec.SqlExecutor;
import com.customreport.module.dataset.dto.DataScopeRuleRequest;
import com.customreport.module.dataset.dto.DataScopeRuleVO;
import com.customreport.infra.dialect.OuterWhere;
import com.customreport.infra.dialect.ProbeWrapper;
import com.customreport.module.dataset.entity.ReportDataScopeRule;
import com.customreport.module.dataset.entity.ReportDataset;
import com.customreport.module.dataset.mapper.ReportDataScopeRuleMapper;
import com.customreport.module.dataset.mapper.ReportDatasetMapper;
import com.customreport.module.user.entity.SysRole;
import com.customreport.module.user.entity.SysUser;
import com.customreport.module.user.entity.SysUserRole;
import com.customreport.module.user.mapper.SysRoleMapper;
import com.customreport.module.user.mapper.SysUserMapper;
import com.customreport.module.user.mapper.SysUserRoleMapper;
import com.customreport.security.LoginUser;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Phase 3: 行级数据权限服务。
 * <p>
 * 加载 Dataset 上的行级权限规则，按角色过滤，解析上下文变量，将规则拼接到 SQL 的 WHERE 子句中。
 * 规则之间支持 AND/OR 逻辑连接符。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DataScopeService {

    private final ReportDataScopeRuleMapper ruleMapper;
    private final ReportDatasetMapper datasetMapper;
    private final SysUserMapper sysUserMapper;
    private final SysUserRoleMapper sysUserRoleMapper;
    private final SysRoleMapper sysRoleMapper;
    private final SqlExecutor sqlExecutor;

    // ===== CRUD =====

    public List<DataScopeRuleVO> listRules(Long datasetId) {
        ensureDatasetAccess(datasetId);
        List<ReportDataScopeRule> rules = ruleMapper.selectByDatasetId(datasetId);
        // 一次性加载角色信息
        Map<Long, String> roleNames = loadRoleNames(rules);
        return rules.stream()
            .map(r -> toVO(r, roleNames))
            .toList();
    }

    @Transactional
    public Long createRule(Long datasetId, DataScopeRuleRequest request) {
        ensureDatasetManage(datasetId);
        validateRequest(request);
        ReportDataScopeRule rule = new ReportDataScopeRule();
        rule.setDatasetId(datasetId);
        rule.setFieldName(request.getFieldName().trim());
        rule.setOperator(request.getOperator() != null ? request.getOperator().trim() : "=");
        rule.setValueExpr(request.getValueExpr().trim());
        rule.setDescription(request.getDescription());
        rule.setRoleId(request.getRoleId());
        rule.setLogicOp(request.getLogicOp() != null ? request.getLogicOp().trim().toUpperCase() : "AND");
        rule.setCreatedAt(LocalDateTime.now());
        ruleMapper.insert(rule);
        return rule.getId();
    }

    @Transactional
    public void updateRule(Long datasetId, Long ruleId, DataScopeRuleRequest request) {
        ensureDatasetManage(datasetId);
        validateRequest(request);
        ReportDataScopeRule rule = ruleMapper.selectById(ruleId);
        if (rule == null || !rule.getDatasetId().equals(datasetId)) {
            throw new BizException(404, "规则不存在: " + ruleId);
        }
        rule.setFieldName(request.getFieldName().trim());
        rule.setOperator(request.getOperator() != null ? request.getOperator().trim() : "=");
        rule.setValueExpr(request.getValueExpr().trim());
        rule.setDescription(request.getDescription());
        rule.setRoleId(request.getRoleId());
        rule.setLogicOp(request.getLogicOp() != null ? request.getLogicOp().trim().toUpperCase() : "AND");
        rule.setUpdatedAt(LocalDateTime.now());
        ruleMapper.updateById(rule);
    }

    @Transactional
    public void deleteRule(Long datasetId, Long ruleId) {
        ensureDatasetManage(datasetId);
        int affected = ruleMapper.deleteById(ruleId);
        if (affected == 0) throw new BizException(404, "规则不存在: " + ruleId);
    }

    /**
     * 预览: 执行当前规则下的 SQL，返回前 10 行。
     */
    public Map<String, Object> preview(Long datasetId) {
        ensureDatasetManage(datasetId);
        ReportDataset dataset = datasetMapper.selectById(datasetId);
        if (dataset == null) throw new BizException("Dataset 不存在: " + datasetId);

        ResolvedDataScope scope = resolve(datasetId, currentUserId());
        String wrapped = ProbeWrapper.wrapSubqueryPreservingPlaceholders(dataset.getSqlTemplate());
        String finalSql = decorateSql(wrapped, scope) + " LIMIT 10";
        Map<String, Object> scopeParams = scope.params();

        ExecutionResult result = sqlExecutor.execute(dataset.getDatasourceId(), finalSql, scopeParams, 10, 10);

        Map<String, Object> preview = new HashMap<>();
        preview.put("sql", finalSql);
        preview.put("params", scopeParams);
        preview.put("explanation", scope.explanation());
        preview.put("columns", result.getColumns());
        preview.put("rows", result.getRows());
        preview.put("total", result.getTotal());
        return preview;
    }

    /** 预览 SQL 组装(纯函数, 单测直接断言子句顺序): 包装 → 权限WHERE → LIMIT */
    public static String buildPreviewSql(String datasetSql, List<ReportDataScopeRule> rules) {
        String base = ProbeWrapper.wrapSubqueryPreservingPlaceholders(datasetSql);
        String decorated = decorateSqlStatic(base, rules);
        return decorated + " LIMIT 10";
    }

    /**
     * 规则拼接的纯逻辑(实例方法委托): 外层 WHERE 判定用 OuterWhere(引号感知+挖括号),
     * 修复子串判定把内层 WHERE 当外层 → 追加位置非法 的同族缺陷。
     */
    String decorateSql(String sqlTemplate, List<ReportDataScopeRule> rules) {
        return decorateSqlStatic(sqlTemplate, rules);
    }

    public static String decorateSqlStatic(String sqlTemplate, List<ReportDataScopeRule> rules) {
        if (rules == null || rules.isEmpty()) return sqlTemplate;

        String scopeWhere = renderWhereStatic(toRuleGroups(rules, null));
        if (scopeWhere.isBlank()) return sqlTemplate;
        return appendWhere(sqlTemplate, scopeWhere);
    }

    private static String appendWhere(String sqlTemplate, String scopeWhere) {
        if (OuterWhere.exists(sqlTemplate)) {
            return sqlTemplate + " AND " + scopeWhere;
        }
        return sqlTemplate + " WHERE " + scopeWhere;
    }

    /**
     * 解析当前用户在该 Dataset 上的行级权限。
     * <p>语义: 全局规则全部 AND，角色组内按各规则 logicOp 连接，角色组之间 OR。
     * 最终条件为 {@code (全局规则) AND ((角色A规则) OR (角色B规则))}。
     */
    public ResolvedDataScope resolve(Long datasetId) {
        LoginUser user = currentUser();
        if (user == null || user.getUserId() == null) {
            throw new BizException(401, "未登录");
        }
        return resolve(datasetId, user.getUserId());
    }

    /**
     * 按显式用户身份解析行级权限。后台任务必须传任务所有者，不能依赖线程 SecurityContext。
     */
    public ResolvedDataScope resolve(Long datasetId, Long userId) {
        ResolvedUser user = loadActiveUser(userId);
        List<String> roles = user.roleCodes();
        if (user.superAdmin()) {
            return bypass("SUPER_ADMIN bypasses row-level rules", roles);
        }
        if (user.ordinaryRoleIds().isEmpty()) {
            DataScopeExplanation explanation = new DataScopeExplanation(
                "DENY", false, List.copyOf(roles), "UNION", "AND",
                "No ordinary role: fail closed", List.of(), "1 = 0", Map.of());
            return new ResolvedDataScope(List.of(), Map.of(), explanation);
        }

        List<ReportDataScopeRule> rules = ruleMapper.selectByDatasetIdAndRoles(datasetId, user.userId());
        List<DataScopeRuleGroup> groups = toRuleGroups(rules, roleMetadata(rules));
        Map<String, Object> params = resolveRuleParams(rules, user);
        String where = renderWhere(groups);
        if (groups.isEmpty()) {
            DataScopeExplanation explanation = new DataScopeExplanation(
                "NO_RULES", false, List.copyOf(roles), "UNION", "AND",
                "No matching rules: no row-level restriction",
                List.of(), "", Map.of());
            return new ResolvedDataScope(List.of(), Map.of(), explanation);
        }
        DataScopeExplanation explanation = explain(roles, groups, where, params, false);
        return new ResolvedDataScope(groups, Collections.unmodifiableMap(new HashMap<>(params)), explanation);
    }

    public DataScopeExplanation explain(Long datasetId) {
        return resolve(datasetId).explanation();
    }

    public DataScopeExplanation explain(Long datasetId, Long userId) {
        return resolve(datasetId, userId).explanation();
    }

    /** 管理端权限解释：只允许 Dataset 所有者或 SUPER_ADMIN 查看。 */
    public DataScopeExplanation explainForManagement(Long datasetId) {
        ensureDatasetManage(datasetId);
        return explain(datasetId, currentUserId());
    }

    /** 将已解析的权限应用到 SQL；空 where 表示无规则，1 = 0 表示 fail-closed。 */
    public String decorateSql(String sqlTemplate, ResolvedDataScope scope) {
        if (scope == null || scope.explanation().whereClause().isBlank()) return sqlTemplate;
        return appendWhere(sqlTemplate, scope.explanation().whereClause());
    }

    // ===== 核心数据权限逻辑 =====

    /**
     * 加载指定 Dataset 上对当前用户可见的权限规则。
     * 按角色过滤: 全局规则(role_id IS NULL) + 匹配当前用户角色的规则。
     */
    public List<ReportDataScopeRule> loadRules(Long datasetId) {
        LoginUser user = currentUser();
        if (user == null || user.getUserId() == null) return List.of();
        return ruleMapper.selectByDatasetIdAndRoles(datasetId, user.getUserId());
    }

    /**
     * 判断当前用户是否需要跳过行级权限（SUPER_ADMIN 跳过）。
     */
    public boolean shouldSkip() {
        LoginUser user = currentUser();
        if (user == null || user.getUserId() == null) return false;
        return loadActiveUser(user.getUserId()).superAdmin();
    }

    /**
     * 解析规则中的上下文变量为实际参数值。
     *
     * @param rules 权限规则列表
     * @return scopeParamsMap — key 为 _scope_{ruleId}
     */
    public Map<String, Object> resolveRuleParams(List<ReportDataScopeRule> rules) {
        if (rules == null || rules.isEmpty()) return Map.of();

        LoginUser user = currentUser();
        if (user == null || user.getUserId() == null) throw new BizException(401, "未登录");
        return resolveRuleParams(rules, loadActiveUser(user.getUserId()));
    }

    /**
     * 将行级权限规则拼接到 SQL 模板的 WHERE 子句中。
     * <p>
     * 多条规则按 logicOp（AND/OR）连接。
     * 首条规则前不拼接逻辑符。
     */
    // ===== private helpers =====

    private static List<DataScopeRuleGroup> toRuleGroups(List<ReportDataScopeRule> rules,
                                                         Map<Long, RoleMeta> roleMetadata) {
        if (rules == null || rules.isEmpty()) return List.of();
        Map<Long, List<ReportDataScopeRule>> roleGroups = new LinkedHashMap<>();
        List<ReportDataScopeRule> globalRules = new ArrayList<>();
        Set<Long> seenRuleIds = new LinkedHashSet<>();
        for (ReportDataScopeRule rule : rules) {
            if (rule == null) continue;
            Long identity = rule.getId();
            if (identity != null && !seenRuleIds.add(identity)) continue;
            if (rule.getRoleId() == null) globalRules.add(rule);
            else roleGroups.computeIfAbsent(rule.getRoleId(), ignored -> new ArrayList<>()).add(rule);
        }

        List<DataScopeRuleGroup> groups = new ArrayList<>();
        if (!globalRules.isEmpty()) {
            groups.add(new DataScopeRuleGroup(null, null, "全局规则", List.copyOf(globalRules)));
        }
        for (Map.Entry<Long, List<ReportDataScopeRule>> entry : roleGroups.entrySet()) {
            RoleMeta meta = roleMetadata != null ? roleMetadata.get(entry.getKey()) : null;
            String code = meta != null ? meta.code() : null;
            String label = meta != null ? meta.label() : "角色#" + entry.getKey();
            groups.add(new DataScopeRuleGroup(entry.getKey(), code, label, List.copyOf(entry.getValue())));
        }
        return List.copyOf(groups);
    }

    private static String renderWhereStatic(List<DataScopeRuleGroup> groups) {
        if (groups == null || groups.isEmpty()) return "";
        List<DataScopeRuleGroup> global = groups.stream().filter(g -> g.roleId() == null).toList();
        List<DataScopeRuleGroup> roles = groups.stream().filter(g -> g.roleId() != null).toList();

        List<String> clauses = new ArrayList<>();
        if (!global.isEmpty()) {
            String globalClause = renderGroup(global.get(0));
            String wrapped = global.size() == 1 && global.get(0).rules().size() == 1
                ? globalClause : "(" + globalClause + ")";
            clauses.add(wrapped);
        }
        if (!roles.isEmpty()) {
            String roleClause = roles.stream()
                .map(DataScopeService::renderGroup)
                .map(DataScopeService::wrapGroup)
                .collect(Collectors.joining(" OR "));
            clauses.add(roles.size() == 1 ? roleClause : "(" + roleClause + ")");
        }
        return String.join(" AND ", clauses);
    }

    private String renderWhere(List<DataScopeRuleGroup> groups) {
        return renderWhereStatic(groups);
    }

    private static String renderGroup(DataScopeRuleGroup group) {
        StringBuilder sql = new StringBuilder();
        for (int i = 0; i < group.rules().size(); i++) {
            ReportDataScopeRule rule = group.rules().get(i);
            if (i > 0) {
                sql.append("OR".equalsIgnoreCase(rule.getLogicOp()) ? " OR " : " AND ");
            }
            sql.append(renderRule(rule));
        }
        return sql.toString();
    }

    private static String wrapGroup(String clause) {
        return "(" + clause + ")";
    }

    private static String renderRule(ReportDataScopeRule rule) {
        String paramName = "_scope_" + rule.getId();
        String field = rule.getFieldName();
        String op = rule.getOperator() != null ? rule.getOperator().trim().toUpperCase() : "=";
        return switch (op) {
            case "IN" -> field + " IN (#{" + paramName + "})";
            case "LIKE" -> field + " LIKE #{" + paramName + "}";
            default -> field + " = #{" + paramName + "}";
        };
    }

    private DataScopeExplanation explain(List<String> roles, List<DataScopeRuleGroup> groups,
                                         String where, Map<String, Object> params, boolean skipped) {
        List<DataScopeExplanation.Group> explainedGroups = new ArrayList<>();
        for (DataScopeRuleGroup group : groups) {
            List<DataScopeExplanation.Rule> explainedRules = new ArrayList<>();
            for (ReportDataScopeRule rule : group.rules()) {
                String sql = renderRule(rule);
                explainedRules.add(new DataScopeExplanation.Rule(
                    rule.getId(), rule.getFieldName(), normalizedOperator(rule.getOperator()),
                    rule.getValueExpr(), normalizedLogic(rule.getLogicOp()),
                    params.get("_scope_" + rule.getId()), sql));
            }
            String groupSql = renderGroup(group);
            explainedGroups.add(new DataScopeExplanation.Group(
                group.roleId() == null ? "GLOBAL" : "ROLE_" + group.roleId(),
                group.roleLabel(), group.roleId(), group.roleCode(),
                group.roleId() == null ? "AND" : "GROUP",
                List.copyOf(explainedRules), groupSql));
        }
        return new DataScopeExplanation(
            "ROW_LEVEL",
            skipped,
            List.copyOf(roles),
            "UNION",
            "AND",
            skipped ? "SUPER_ADMIN bypasses row-level rules"
                : "(global rules) AND ((role A rules) OR (role B rules))",
            List.copyOf(explainedGroups),
            where,
            Collections.unmodifiableMap(new HashMap<>(params))
        );
    }

    private ResolvedDataScope bypass(String reason, List<String> roles) {
        DataScopeExplanation explanation = new DataScopeExplanation(
            "BYPASS", true, List.copyOf(roles), "UNION", "AND", reason,
            List.of(), "", Map.of());
        return new ResolvedDataScope(List.of(), Map.of(), explanation);
    }

    private Map<Long, RoleMeta> roleMetadata(List<ReportDataScopeRule> rules) {
        Map<Long, RoleMeta> result = new HashMap<>();
        List<Long> roleIds = rules.stream()
            .map(ReportDataScopeRule::getRoleId)
            .filter(Objects::nonNull)
            .distinct()
            .toList();
        if (roleIds.isEmpty()) return result;
        for (SysRole role : sysRoleMapper.selectBatchIds(roleIds)) {
            if (role != null && role.getId() != null) {
                result.put(role.getId(), new RoleMeta(
                    role.getCode(), role.getName() + " (" + role.getCode() + ")"));
            }
        }
        return result;
    }

    private ResolvedUser loadActiveUser(Long userId) {
        if (userId == null) throw new BizException(401, "缺少数据权限用户身份");
        SysUser user = sysUserMapper.selectById(userId);
        if (user == null || user.getStatus() == null || user.getStatus() != 1) {
            throw new BizException(403, "数据权限用户不存在或已停用: " + userId);
        }
        List<Long> roleIds = sysUserRoleMapper.selectByUserId(userId).stream()
            .map(SysUserRole::getRoleId)
            .filter(Objects::nonNull)
            .distinct()
            .toList();
        List<SysRole> roles = roleIds.isEmpty() ? List.of() : sysRoleMapper.selectBatchIds(roleIds);
        Map<Long, SysRole> roleById = roles.stream()
            .filter(role -> role != null && role.getId() != null)
            .collect(Collectors.toMap(SysRole::getId, role -> role, (left, right) -> left,
                LinkedHashMap::new));
        LinkedHashSet<Long> activeRoleIds = new LinkedHashSet<>();
        LinkedHashSet<String> roleCodes = new LinkedHashSet<>();
        LinkedHashSet<String> ordinaryRoleCodes = new LinkedHashSet<>();
        LinkedHashSet<Long> ordinaryRoleIds = new LinkedHashSet<>();
        boolean superAdmin = false;
        for (Long roleId : roleIds) {
            SysRole role = roleById.get(roleId);
            if (role == null) continue;
            activeRoleIds.add(roleId);
            String code = normalizeRoleCode(role.getCode());
            if (code != null) roleCodes.add(code);
            if ("SUPER_ADMIN".equals(code)) {
                superAdmin = true;
            } else {
                ordinaryRoleIds.add(roleId);
                if (code != null) ordinaryRoleCodes.add(code);
            }
        }
        return new ResolvedUser(user.getId(), user.getDeptId(), List.copyOf(activeRoleIds),
            List.copyOf(roleCodes), List.copyOf(ordinaryRoleCodes),
            List.copyOf(ordinaryRoleIds), superAdmin);
    }

    private static String normalizeRoleCode(String code) {
        if (code == null) return null;
        String normalized = code.trim();
        return normalized.isEmpty() ? null : normalized;
    }

    private Map<String, Object> resolveRuleParams(List<ReportDataScopeRule> rules, ResolvedUser user) {
        if (rules == null || rules.isEmpty()) return Map.of();
        Map<String, Object> params = new HashMap<>();
        for (ReportDataScopeRule rule : rules) {
            String paramName = "_scope_" + rule.getId();
            String expr = rule.getValueExpr() != null ? rule.getValueExpr().trim() : "";
            switch (expr) {
                case "#{userId}" -> params.put(paramName, user.userId());
                case "#{deptId}" -> params.put(paramName, user.deptId());
                case "#{roleCode}" -> params.put(paramName, user.ordinaryRoleCodes());
                default -> params.put(paramName, expr);
            }
        }
        return params;
    }

    record ResolvedUser(
        Long userId,
        Long deptId,
        List<Long> roleIds,
        List<String> roleCodes,
        List<String> ordinaryRoleCodes,
        List<Long> ordinaryRoleIds,
        boolean superAdmin
    ) {}

    private static String normalizedOperator(String op) {
        return op == null ? "=" : op.trim().toUpperCase();
    }

    private static String normalizedLogic(String op) {
        return "OR".equalsIgnoreCase(op) ? "OR" : "AND";
    }

    private record RoleMeta(String code, String label) {}

    private void validateRequest(DataScopeRuleRequest request) {
        if (request.getFieldName() == null || request.getFieldName().isBlank())
            throw new BizException("fieldName 不能为空");
        if (request.getValueExpr() == null || request.getValueExpr().isBlank())
            throw new BizException("valueExpr 不能为空");
        String op = request.getOperator() != null ? request.getOperator().trim() : "=";
        if (!List.of("=", "IN", "LIKE").contains(op.toUpperCase()))
            throw new BizException("操作符仅支持 =, IN, LIKE");
        if ("#{roleCode}".equals(request.getValueExpr().trim()) && !"IN".equalsIgnoreCase(op))
            throw new BizException("roleCode 占位符仅支持 IN 操作符");
        String logic = request.getLogicOp() != null ? request.getLogicOp().trim() : "AND";
        if (!List.of("AND", "OR").contains(logic.toUpperCase()))
            throw new BizException("logicOp 仅支持 AND 或 OR");
    }

    private void ensureDatasetAccess(Long datasetId) {
        ReportDataset dataset = datasetMapper.selectById(datasetId);
        if (dataset == null) throw new BizException("Dataset 不存在: " + datasetId);
        ResolvedUser user = loadActiveUser(currentUserId());
        if (user.superAdmin()) return;
        if (!Objects.equals(dataset.getOwnerId(), user.userId()))
            throw new BizException(403, "无权限访问此 Dataset");
    }

    private void ensureDatasetManage(Long datasetId) {
        ReportDataset dataset = datasetMapper.selectById(datasetId);
        if (dataset == null) throw new BizException("Dataset 不存在: " + datasetId);
        ResolvedUser user = loadActiveUser(currentUserId());
        if (user.superAdmin()) return;
        if (!Objects.equals(dataset.getOwnerId(), user.userId()))
            throw new BizException(403, "仅 Dataset 所有者或 SUPER_ADMIN 可操作");
    }

    private Map<Long, String> loadRoleNames(List<ReportDataScopeRule> rules) {
        Map<Long, String> map = new HashMap<>();
        for (ReportDataScopeRule r : rules) {
            if (r.getRoleId() != null && !map.containsKey(r.getRoleId())) {
                SysRole role = sysRoleMapper.selectById(r.getRoleId());
                map.put(r.getRoleId(), role != null ? role.getName() + " (" + role.getCode() + ")" : "角色#" + r.getRoleId());
            }
        }
        return map;
    }

    private DataScopeRuleVO toVO(ReportDataScopeRule rule, Map<Long, String> roleNames) {
        DataScopeRuleVO vo = new DataScopeRuleVO();
        vo.setId(rule.getId());
        vo.setDatasetId(rule.getDatasetId());
        vo.setRoleId(rule.getRoleId());
        vo.setRoleName(rule.getRoleId() != null ? roleNames.get(rule.getRoleId()) : null);
        vo.setLogicOp(rule.getLogicOp());
        vo.setFieldName(rule.getFieldName());
        vo.setOperator(rule.getOperator());
        vo.setValueExpr(rule.getValueExpr());
        vo.setDescription(rule.getDescription());
        vo.setCreatedAt(rule.getCreatedAt());
        vo.setUpdatedAt(rule.getUpdatedAt());
        return vo;
    }

    private LoginUser currentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof LoginUser user)) {
            return null;
        }
        return user;
    }

    private Long currentUserId() {
        LoginUser user = currentUser();
        if (user == null || user.getUserId() == null) {
            throw new BizException(401, "未登录");
        }
        return user.getUserId();
    }
}
