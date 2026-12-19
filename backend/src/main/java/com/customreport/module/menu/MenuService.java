/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.menu;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.customreport.common.BizException;
import com.customreport.common.TenantContext;
import com.customreport.common.contract.TenantFeatureEntitlements;
import com.customreport.config.TenantDeploymentProperties;
import com.customreport.infra.audit.AdminAuditService;
import com.customreport.module.license.LicenseFeature;
import com.customreport.module.license.LicenseService;
import com.customreport.module.menu.dto.MenuRequest;
import com.customreport.module.menu.entity.SysMenu;
import com.customreport.module.menu.mapper.SysMenuMapper;
import com.customreport.module.user.service.RoleAdminService;
import com.customreport.security.LoginUser;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Supplier;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class MenuService {
    private static final Map<String, SysMenu> ROUTES = MenuDefaults.byPath();
    private final SysMenuMapper mapper;
    private final LicenseService licenseService;
    private final TenantFeatureEntitlements entitlements;
    private final TenantDeploymentProperties deployment;
    private final RoleAdminService roles;
    private final AdminAuditService audit;

    public List<SysMenu> current() {
        LoginUser user = currentUser();
        entitlements.requireMenuTenant();
        Set<String> features = Set.of();
        if (TenantContext.requireTenantId() != 1L) {
            try {
                features = entitlements.activeFeatureKeys(TenantContext.requireTenantId());
            } catch (BizException e) {
                if (e.getCode() != 403 && e.getCode() != 409) throw e;
            }
        }
        List<SysMenu> all = rows();
        for (SysMenu menu : all) {
            List<String> required = roleCodes(menu.getRequiredRoles());
            boolean roleAllowed = required.isEmpty() || required.stream().anyMatch(user.getRoles()::contains);
            // 菜单配置不能降低静态管理页和平台页的最低权限。
            SysMenu defaults = ROUTES.get(menu.getPath());
            if (defaults != null && !roleCodes(defaults.getRequiredRoles()).isEmpty()) {
                roleAllowed &= roleCodes(defaults.getRequiredRoles()).stream().anyMatch(user.getRoles()::contains);
            }
            boolean platformAllowed = !(Boolean.TRUE.equals(menu.getPlatformOnly())
                || defaults != null && Boolean.TRUE.equals(defaults.getPlatformOnly()))
                || (TenantContext.requireTenantId() == 1L && (
                "admin-menus".equals(defaults == null ? menu.getCode() : defaults.getCode())
                    ? user.getRoles().contains("SUPER_ADMIN")
                        : !deployment.isSingleTenant() && user.getRoles().contains("PLATFORM_OPERATOR")));
            // 内置页面的授权标识以内置定义为准；自定义页面沿用自身配置。
            // 非空但无法识别的标识必须保守锁定，不能按基础功能放行。
            String featureKey = blankToNull(defaults == null ? menu.getFeatureKey() : defaults.getFeatureKey());
            menu.setFeatureKey(featureKey);
            LicenseFeature feature = LicenseFeature.fromKey(featureKey);
            menu.setLocked(featureKey != null && (feature == null
                || !licenseService.hasFeature(feature)
                || (TenantContext.requireTenantId() != 1L && !features.contains(feature.getKey()))));
            boolean channelAllowed = entitlements.allowsMenu(menu.getCode(), menu.getPath(),
                "DIR".equals(menu.getMenuType()));
            menu.setAccessible(Boolean.TRUE.equals(menu.getEnabled()) && roleAllowed && platformAllowed
                && channelAllowed && !menu.isLocked());
            if (!channelAllowed || !roleAllowed || !platformAllowed || !Boolean.TRUE.equals(menu.getEnabled())
                || (menu.isLocked() && "HIDE".equals(menu.getLockedBehavior()))) menu.setVisible(false);
        }
        return tree(all, null, true, true);
    }

    public List<SysMenu> adminTree() {
        requireAdmin();
        List<SysMenu> all = rows();
        for (SysMenu menu : all) {
            menu.setAccessible(true);
            menu.setVisible(Boolean.TRUE.equals(menu.getVisible()));
            menu.setChildren(List.of());
        }
        return adminTree(all, null);
    }

    public List<SysMenu> routeOptions() {
        requireAdmin();
        return MenuDefaults.rows().stream().filter(row -> "MENU".equals(row.getMenuType())).toList();
    }

    @Transactional
    public Long save(Long id, MenuRequest request, HttpServletRequest http) {
        requireAdmin();
        return audited(id == null ? "MENU_CREATE" : "MENU_UPDATE", id, http, () -> {
            SysMenu before = id == null ? null : require(id);
            SysMenu menu = new SysMenu();
            BeanUtils.copyProperties(request, menu);
            menu.setId(id);
            menu.setTitle(request.getTitle().trim());
            menu.setPath(blankToNull(request.getPath()));
            // 内置页面的功能授权由内置定义派生：历史数据里该列为空时不会退化成基础功能，
            // 管理员也无法通过保存请求降低或清空授权要求。
            menu.setFeatureKey(builtinFeatureKey(menu.getPath(), request.getFeatureKey()));
            menu.setRequiredRoles(String.join(",", roleCodes(request.getRequiredRoles())));
            menu.setBuiltin(before != null && Boolean.TRUE.equals(before.getBuiltin()));
            if (before != null && Boolean.TRUE.equals(before.getBuiltin()) && (
                !Objects.equals(before.getCode(), menu.getCode()) || !Objects.equals(before.getPath(), menu.getPath())
                || !Objects.equals(before.getMenuType(), menu.getMenuType())
                || !Objects.equals(builtinFeatureKey(before.getPath(), before.getFeatureKey()),
                    menu.getFeatureKey())
                || !Objects.equals(before.getPlatformOnly(), menu.getPlatformOnly()))) {
                throw new BizException(400, "内置菜单的编码、页面、类型、功能授权与平台限定不可修改");
            }
            validate(menu, rows());
            menu.setUpdatedAt(LocalDateTime.now());
            if (before == null) {
                menu.setCreatedAt(LocalDateTime.now());
                mapper.insert(menu);
            } else mapper.updateById(menu);
            return menu;
        }).getId();
    }

    @Transactional
    public void move(Long id, Long parentId, int sortOrder, HttpServletRequest http) {
        requireAdmin();
        audited("MENU_MOVE", id, http, () -> {
            SysMenu menu = require(id);
            menu.setParentId(parentId);
            List<SysMenu> all = rows();
            validate(menu, all);
            List<SysMenu> siblings = new ArrayList<>(all.stream()
                .filter(row -> Objects.equals(row.getParentId(), parentId) && !id.equals(row.getId())).toList());
            siblings.add(Math.min(Math.max(sortOrder, 0), siblings.size()), menu);
            for (int i = 0; i < siblings.size(); i++) {
                SysMenu sibling = siblings.get(i);
                sibling.setSortOrder(i * 10);
                sibling.setUpdatedAt(LocalDateTime.now());
                mapper.updateById(sibling);
            }
            return menu;
        });
    }

    @Transactional
    public void delete(Long id, HttpServletRequest http) {
        requireAdmin();
        audited("MENU_DELETE", id, http, () -> {
            SysMenu menu = require(id);
            if (Boolean.TRUE.equals(menu.getBuiltin())) throw new BizException(400, "内置菜单不可删除");
            if (rows().stream().anyMatch(row -> id.equals(row.getParentId()))) {
                throw new BizException(400, "请先移除子菜单");
            }
            mapper.deleteById(id);
            return menu;
        });
    }

    @Transactional
    public void reset(HttpServletRequest http) {
        requireAdmin();
        audited("MENU_RESET", null, http, () -> {
            Map<String, SysMenu> existing = rows().stream().collect(Collectors.toMap(SysMenu::getCode, row -> row));
            List<SysMenu> defaults = MenuDefaults.rows();
            for (SysMenu menu : defaults) {
                SysMenu before = existing.get(menu.getCode());
                // 父子关系在第二轮按 code 统一回填，避免依赖插入顺序
                menu.setParentId(null);
                menu.setUpdatedAt(LocalDateTime.now());
                if (before == null) {
                    menu.setCreatedAt(LocalDateTime.now());
                    mapper.insert(menu);
                } else {
                    menu.setId(before.getId());
                    mapper.updateById(menu);
                }
            }
            Map<String, SysMenu> byCode = rows().stream().collect(Collectors.toMap(SysMenu::getCode, row -> row));
            for (SysMenu menu : defaults) {
                if (menu.getParentCode() == null) continue;
                SysMenu parent = byCode.get(menu.getParentCode());
                SysMenu row = byCode.get(menu.getCode());
                if (parent == null || row == null || Objects.equals(row.getParentId(), parent.getId())) continue;
                row.setParentId(parent.getId());
                row.setUpdatedAt(LocalDateTime.now());
                mapper.updateById(row);
            }
            return null;
        });
    }

    private void validate(SysMenu menu, List<SysMenu> all) {
        if (all.stream().anyMatch(row -> !Objects.equals(row.getId(), menu.getId())
            && row.getCode().equals(menu.getCode()))) {
            throw new BizException(400, "菜单编码已存在");
        }
        if ("DIR".equals(menu.getMenuType())) {
            if (menu.getPath() != null || menu.getFeatureKey() != null || "VIP".equals(menu.getCategory())) {
                throw new BizException(400, "目录不能绑定页面或商业功能");
            }
        } else {
            SysMenu route = ROUTES.get(menu.getPath());
            if (route == null) throw new BizException(400, "请选择已注册的站内页面路径");
            if (!Objects.equals(route.getFeatureKey(), menu.getFeatureKey())
                || Objects.equals(route.getCategory(), "VIP") != Objects.equals(menu.getCategory(), "VIP")
                || !roleCodes(menu.getRequiredRoles()).containsAll(roleCodes(route.getRequiredRoles()))
                || Boolean.TRUE.equals(route.getPlatformOnly()) && !Boolean.TRUE.equals(menu.getPlatformOnly())) {
                throw new BizException(400, "菜单不能降低页面的角色、平台或商业授权要求");
            }
        }
        // 授权标识只能取已登记的商业功能；VIP 分类必须绑定，非 VIP 分类也可绑定
        // （大屏、采集、审批等增强页面挂在常规目录下，不能靠分类判断是否授权）。
        if (("VIP".equals(menu.getCategory()) && menu.getFeatureKey() == null)
            || (menu.getFeatureKey() != null
                && LicenseFeature.fromKey(menu.getFeatureKey()) == null)) {
            throw new BizException(400, "VIP 菜单必须绑定有效商业功能");
        }
        Set<String> knownRoles = roles.options().stream().map(role -> role.getCode()).collect(Collectors.toSet());
        if (!knownRoles.containsAll(roleCodes(menu.getRequiredRoles()))) throw new BizException(400, "包含不存在的角色编码");
        Map<Long, SysMenu> byId = all.stream().collect(Collectors.toMap(SysMenu::getId, row -> row));
        Long parent = menu.getParentId();
        Set<Long> visited = new HashSet<>();
        while (parent != null) {
            if (parent.equals(menu.getId()) || !visited.add(parent)) throw new BizException(400, "菜单不能形成循环层级");
            SysMenu ancestor = byId.get(parent);
            if (ancestor == null || !"DIR".equals(ancestor.getMenuType())) throw new BizException(400, "父菜单必须是已有目录");
            parent = ancestor.getParentId();
        }
        if (!"DIR".equals(menu.getMenuType()) && menu.getId() != null
            && all.stream().anyMatch(row -> menu.getId().equals(row.getParentId()))) {
            throw new BizException(400, "包含子菜单的目录不能改为页面");
        }
        if ("home".equals(menu.getCode()) && (
            !Boolean.TRUE.equals(menu.getEnabled()) || !Boolean.TRUE.equals(menu.getVisible())
            || menu.getParentId() != null || !Objects.equals(menu.getRequiredRoles(), ""))) {
            throw new BizException(400, "首页必须保持启用、可见及默认角色，且位于顶级");
        }
        // 菜单管理允许收进目录，但必须始终启用、可见并仅限超级管理员
        if ("admin-menus".equals(menu.getCode()) && (
            !Boolean.TRUE.equals(menu.getEnabled()) || !Boolean.TRUE.equals(menu.getVisible())
            || !Objects.equals(menu.getRequiredRoles(), "SUPER_ADMIN"))) {
            throw new BizException(400, "菜单管理必须保持启用、可见并仅限超级管理员");
        }
    }

    private List<SysMenu> tree(List<SysMenu> rows, Long parent, boolean allowed, boolean visible) {
        List<SysMenu> result = new ArrayList<>();
        for (SysMenu menu : rows) {
            if (!Objects.equals(parent, menu.getParentId())) continue;
            menu.setAccessible(allowed && menu.isAccessible());
            menu.setVisible(visible && Boolean.TRUE.equals(menu.getVisible()));
            menu.setChildren(tree(rows, menu.getId(), menu.isAccessible(), menu.getVisible()));
            // 目录下没有任何可见子项时整组隐藏，避免侧边栏出现空分组
            if ("DIR".equals(menu.getMenuType())
                && menu.getChildren().stream().noneMatch(row -> Boolean.TRUE.equals(row.getVisible()))) {
                menu.setVisible(false);
            }
            result.add(menu);
        }
        return result;
    }

    private List<SysMenu> adminTree(List<SysMenu> rows, Long parent) {
        List<SysMenu> result = new ArrayList<>();
        for (SysMenu menu : rows) {
            if (!Objects.equals(parent, menu.getParentId())) continue;
            menu.setChildren(adminTree(rows, menu.getId()));
            result.add(menu);
        }
        return result;
    }

    private List<SysMenu> rows() {
        return mapper.selectList(new LambdaQueryWrapper<SysMenu>()
            .orderByAsc(SysMenu::getSortOrder).orderByAsc(SysMenu::getId));
    }

    private SysMenu require(Long id) {
        SysMenu menu = mapper.selectById(id);
        if (menu == null) throw new BizException(404, "菜单不存在");
        return menu;
    }

    private void requireAdmin() {
        if (TenantContext.requireTenantId() != 1L || !currentUser().getRoles().contains("SUPER_ADMIN")) {
            throw new BizException(403, "仅默认租户超级管理员可维护全局菜单");
        }
    }

    private LoginUser currentUser() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof LoginUser user) || user.getRoles() == null) {
            throw new BizException(401, "未登录");
        }
        return user;
    }

    private SysMenu audited(String action, Long id, HttpServletRequest request, Supplier<SysMenu> change) {
        long start = System.currentTimeMillis();
        SysMenu before = id == null ? null : require(id);
        Map<String, Object> payload = new LinkedHashMap<>();
        if (before != null) payload.put("before", before);
        try {
            SysMenu result = change.get();
            if (result != null) payload.put("after", result);
            audit.success(action, "sys_menu", result == null ? id : result.getId(),
                result == null ? null : result.getTitle(), payload, start, request);
            return result;
        } catch (RuntimeException e) {
            audit.failure(action, "sys_menu", id, null, Map.of(), e, start, request);
            throw e;
        }
    }

    private static List<String> roleCodes(String value) {
        if (value == null || value.isBlank()) return List.of();
        return Arrays.stream(value.split(",")).map(String::trim).filter(s -> !s.isEmpty()).distinct().toList();
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    /**
     * 内置页面的功能授权取自内置定义，请求值仅在非内置页面上生效。
     * 这样历史库中缺失该列的增强页面不会被当成基础功能，管理员也无法降低内置页面的授权要求。
     */
    private static String builtinFeatureKey(String path, String requested) {
        SysMenu route = path == null ? null : ROUTES.get(path);
        return route == null ? blankToNull(requested) : blankToNull(route.getFeatureKey());
    }
}
