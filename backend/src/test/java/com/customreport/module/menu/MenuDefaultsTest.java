/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.menu;

import com.customreport.module.menu.entity.SysMenu;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class MenuDefaultsTest {

    @Test
    void containsTheRegisteredCommonAdminAndVipPages() {
        var rows = MenuDefaults.rows();

        assertThat(rows).hasSize(37);
        assertThat(rows).extracting(SysMenu::getCode)
            .doesNotHaveDuplicates();
        assertThat(MenuDefaults.byPath()).hasSize(32);
        assertThat(rows.stream().map(SysMenu::getCategory).collect(Collectors.toSet()))
            .containsExactlyInAnyOrderElementsOf(Set.of("COMMON", "ADMIN", "VIP"));
        assertThat(rows.stream().filter(row -> "VIP".equals(row.getCategory())))
            .allMatch(row -> row.getFeatureKey() != null);
        assertThat(MenuDefaults.byPath()).containsKeys("/home", "/admin/menus", "/print-templates");
    }

    @Test
    void groupsPagesUnderDirectoryMenus() {
        var rows = MenuDefaults.rows();
        Map<String, SysMenu> byCode = rows.stream().collect(Collectors.toMap(SysMenu::getCode, row -> row));
        var dirs = rows.stream().filter(row -> "DIR".equals(row.getMenuType())).toList();

        assertThat(dirs).hasSize(5);
        assertThat(dirs).extracting(SysMenu::getTitle)
            .containsExactlyInAnyOrder("工作台", "报表开发", "运维监控", "系统设置", "增值功能");
        assertThat(dirs).allMatch(dir -> dir.getPath() == null && dir.getParentCode() == null);

        var pages = rows.stream().filter(row -> "MENU".equals(row.getMenuType())).toList();
        assertThat(pages).hasSize(32);
        assertThat(pages.stream().filter(page -> !"home".equals(page.getCode()))).allSatisfy(page -> {
            assertThat(page.getPath()).isNotNull();
            assertThat(page.getParentCode()).isNotNull();
            assertThat(byCode).containsKey(page.getParentCode());
            assertThat(byCode.get(page.getParentCode()).getMenuType()).isEqualTo("DIR");
        });
        // 首页保持顶级，其余页面全部落在二级目录内
        assertThat(pages.stream().filter(page -> page.getParentCode() == null))
            .extracting(SysMenu::getCode).containsExactly("home");
    }
}
