/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.message.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.customreport.module.message.entity.SysMessage;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface SysMessageMapper extends BaseMapper<SysMessage> {

    @Select("SELECT COUNT(*) FROM sys_message WHERE user_id = #{userId} AND is_read = 0")
    int countUnread(Long userId);

    @Update("UPDATE sys_message SET is_read = 1, read_at = now() " +
            "WHERE user_id = #{userId} AND is_read = 0")
    int markAllRead(Long userId);
}
