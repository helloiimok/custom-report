/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.dict;

import com.customreport.common.BizException;
import com.customreport.module.dict.entity.SysDict;
import com.customreport.module.dict.entity.SysDictType;
import com.customreport.module.dict.mapper.SysDictMapper;
import com.customreport.module.dict.mapper.SysDictTypeMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class DictService {

    private final SysDictTypeMapper typeMapper;
    private final SysDictMapper dictMapper;

    public List<SysDictType> listTypes() {
        return typeMapper.selectList(null);
    }

    @Transactional
    public Long createType(SysDictType t) {
        if (t.getTypeCode() == null || t.getTypeCode().isBlank()) throw new BizException("类型编码不能为空");
        if (t.getTypeName() == null || t.getTypeName().isBlank()) throw new BizException("类型名称不能为空");
        if (typeMapper.selectList(new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<SysDictType>().eq("type_code", t.getTypeCode())).size() > 0) {
            throw new BizException("类型编码已存在: " + t.getTypeCode());
        }
        typeMapper.insert(t);
        return t.getId();
    }

    @Transactional
    public void updateType(SysDictType t) {
        if (t.getId() == null) throw new BizException("id 不能为空");
        typeMapper.updateById(t);
    }

    @Transactional
    public void deleteType(Long id) {
        SysDictType t = typeMapper.selectById(id);
        if (t == null) throw new BizException("字典类型不存在");
        // 同时删 dict 项
        dictMapper.delete(new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<SysDict>().eq("type_code", t.getTypeCode()));
        typeMapper.deleteById(id);
    }

    public List<SysDict> listItems(String typeCode) {
        return dictMapper.selectList(new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<SysDict>().eq("type_code", typeCode).orderByAsc("sort_order", "id"));
    }

    public List<SysDict> listActiveItems(String typeCode) {
        return dictMapper.selectActiveByType(typeCode);
    }

    @Transactional
    public Long createItem(SysDict d) {
        if (d.getTypeCode() == null || d.getTypeCode().isBlank()) throw new BizException("类型编码不能为空");
        if (d.getCode() == null || d.getCode().isBlank()) throw new BizException("字典编码不能为空");
        if (d.getLabel() == null || d.getLabel().isBlank()) throw new BizException("字典标签不能为空");
        if (d.getStatus() == null) d.setStatus(1);
        dictMapper.insert(d);
        return d.getId();
    }

    @Transactional
    public void updateItem(SysDict d) {
        if (d.getId() == null) throw new BizException("id 不能为空");
        dictMapper.updateById(d);
    }

    @Transactional
    public void deleteItem(Long id) {
        dictMapper.deleteById(id);
    }
}
