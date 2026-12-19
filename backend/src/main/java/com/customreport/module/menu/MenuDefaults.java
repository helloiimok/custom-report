/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.menu;

import com.customreport.module.menu.entity.SysMenu;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

final class MenuDefaults {
    private MenuDefaults() {}

    static List<SysMenu> rows() {
        return Arrays.stream(DATA.strip().split("\n")).map(line -> {
            String[] v = line.strip().split("\\|", -1);
            SysMenu menu = new SysMenu();
            menu.setCode(v[0]); menu.setTitle(v[1]);
            menu.setPath(v[2].isEmpty() ? null : v[2]); menu.setIcon(v[3]);
            menu.setCategory(v[4]); menu.setRequiredRoles(v[5]);
            menu.setFeatureKey(v[6].isEmpty() ? null : v[6]);
            menu.setSortOrder(Integer.parseInt(v[7]));
            menu.setPlatformOnly(Boolean.parseBoolean(v[8])); menu.setLockedBehavior(v[9]);
            menu.setMenuType(v.length > 10 ? v[10] : "MENU");
            menu.setParentCode(v.length > 11 && !v[11].isEmpty() ? v[11] : null);
            menu.setBuiltin(true); menu.setEnabled(true);
            menu.setVisible(true); menu.setRemark("");
            return menu;
        }).toList();
    }

    static Map<String, SysMenu> byPath() {
        return rows().stream()
            .filter(row -> row.getPath() != null && !row.getPath().isBlank())
            .collect(Collectors.toMap(SysMenu::getPath, Function.identity()));
    }

    /** 列定义：code|title|path|icon|category|requiredRoles|featureKey|sortOrder|platformOnly|lockedBehavior|menuType|parentCode */
    private static final String DATA = """
        home|首页|/home|HomeFilled|COMMON|||10|false|LOCK
        grp-workspace|工作台||Odometer|COMMON|||20|false|LOCK|DIR|
        grp-report|报表开发||DataAnalysis|ADMIN|SUPER_ADMIN||30|false|LOCK|DIR|
        grp-ops|运维监控||Monitor|ADMIN|SUPER_ADMIN||40|false|LOCK|DIR|
        grp-system|系统设置||Setting|ADMIN|SUPER_ADMIN||50|false|LOCK|DIR|
        grp-addon|增值功能||Star|COMMON|||60|false|LOCK|DIR|
        my-reports|我的报表|/my-reports|Menu|COMMON|||10|false|LOCK|MENU|grp-workspace
        dashboards|数据看板|/dashboards|DataBoard|COMMON|||20|false|LOCK|MENU|grp-workspace
        screens|数据大屏|/screens|Monitor|COMMON||screen|25|false|LOCK|MENU|grp-workspace
        data-collections|数据采集|/data-collections|Tickets|COMMON||datacollection|30|false|LOCK|MENU|grp-workspace
        approvals|通用审批|/approvals|Checked|COMMON||approval|40|false|LOCK|MENU|grp-workspace
        leave-requests|请假申请|/leave-requests|Calendar|COMMON||approval|45|false|LOCK|MENU|grp-workspace
        messages|站内消息|/messages|Bell|COMMON|||50|false|LOCK|MENU|grp-workspace
        datasets|数据集|/datasets|Coin|ADMIN|SUPER_ADMIN||10|false|LOCK|MENU|grp-report
        datasources|数据源|/datasources|Coin|ADMIN|SUPER_ADMIN||20|false|LOCK|MENU|grp-report
        reports|报表定义|/reports|Document|ADMIN|SUPER_ADMIN||30|false|LOCK|MENU|grp-report
        categories|报表分类|/categories|Folder|ADMIN|SUPER_ADMIN||40|false|LOCK|MENU|grp-report
        metrics|指标中心|/metrics|Histogram|ADMIN|SUPER_ADMIN||50|false|LOCK|MENU|grp-report
        sql-builder|SQL 构造器|/sql-builder|Edit|ADMIN|SUPER_ADMIN||60|false|LOCK|MENU|grp-report
        execution-logs|执行历史|/execution-logs|Histogram|ADMIN|SUPER_ADMIN||10|false|LOCK|MENU|grp-ops
        export-tasks|导出任务|/export-tasks|Download|ADMIN|SUPER_ADMIN||20|false|LOCK|MENU|grp-ops
        cache-admin|查询缓存|/cache-admin|Collection|ADMIN|SUPER_ADMIN||30|false|LOCK|MENU|grp-ops
        audit-logs|审计日志|/audit-logs|Tickets|ADMIN|SUPER_ADMIN||40|false|LOCK|MENU|grp-ops
        admin-access|用户与权限|/admin/access|User|ADMIN|SUPER_ADMIN||10|false|LOCK|MENU|grp-system
        admin-identity|企业身份|/admin/identity|Connection|ADMIN|SUPER_ADMIN|identity|20|false|LOCK|MENU|grp-system
        dicts|字典管理|/dicts|Collection|ADMIN|SUPER_ADMIN||30|false|LOCK|MENU|grp-system
        dynamic-dicts|参数定义|/dynamic-dicts|Files|ADMIN|SUPER_ADMIN||40|false|LOCK|MENU|grp-system
        ai-assistant|AI 辅助|/ai-assistant|MagicStick|ADMIN|SUPER_ADMIN|ai|50|false|LOCK|MENU|grp-system
        admin-menus|菜单管理|/admin/menus|Operation|ADMIN|SUPER_ADMIN||60|true|LOCK|MENU|grp-system
        admin-tenants|租户运营|/admin/tenants|OfficeBuilding|ADMIN|PLATFORM_OPERATOR|tenant|70|true|LOCK|MENU|grp-system
        subscriptions|我的订阅|/subscriptions|Promotion|VIP||subscription|10|false|HIDE|MENU|grp-addon
        alert-rules|预警规则|/alert-rules|Bell|VIP||alert|20|false|HIDE|MENU|grp-addon
        print-templates|打印模板|/print-templates|Printer|VIP||print|30|false|LOCK|MENU|grp-addon
        schedules|调度任务|/schedules|Clock|VIP|SUPER_ADMIN|schedule|40|false|LOCK|MENU|grp-addon
        lineage|血缘分析|/lineage|Share|VIP|SUPER_ADMIN|lineage|50|false|LOCK|MENU|grp-addon
        embed-tokens|嵌入令牌|/embed-tokens|Link|VIP|SUPER_ADMIN|embed|60|false|LOCK|MENU|grp-addon
        integration|集成应用|/integration|Connection|VIP|SUPER_ADMIN|openapi|70|false|LOCK|MENU|grp-addon
        """;
}
