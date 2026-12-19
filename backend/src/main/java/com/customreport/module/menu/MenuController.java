/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.menu;

import com.customreport.common.R;
import com.customreport.module.menu.dto.MenuRequest;
import com.customreport.module.menu.entity.SysMenu;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/menus")
@RequiredArgsConstructor
public class MenuController {
    private final MenuService service;

    @GetMapping("/current")
    public R<List<SysMenu>> current() { return R.ok(service.current()); }

    @GetMapping("/tree")
    public R<List<SysMenu>> tree() { return R.ok(service.adminTree()); }

    @GetMapping("/routes")
    public R<List<SysMenu>> routes() { return R.ok(service.routeOptions()); }

    @PostMapping
    public R<Long> create(@Valid @RequestBody MenuRequest body, HttpServletRequest request) {
        return R.ok(service.save(null, body, request));
    }

    @PutMapping("/{id}")
    public R<Void> update(@PathVariable Long id, @Valid @RequestBody MenuRequest body, HttpServletRequest request) {
        service.save(id, body, request);
        return R.ok();
    }

    @PutMapping("/{id}/move")
    public R<Void> move(@PathVariable Long id, @Valid @RequestBody MoveRequest body, HttpServletRequest request) {
        service.move(id, body.parentId(), body.sortOrder(), request);
        return R.ok();
    }

    @DeleteMapping("/{id}")
    public R<Void> delete(@PathVariable Long id, HttpServletRequest request) {
        service.delete(id, request);
        return R.ok();
    }

    @PostMapping("/reset")
    public R<Void> reset(HttpServletRequest request) {
        service.reset(request);
        return R.ok();
    }

    public record MoveRequest(@Positive Long parentId, @Min(0) @Max(10000) int sortOrder) {}
}
