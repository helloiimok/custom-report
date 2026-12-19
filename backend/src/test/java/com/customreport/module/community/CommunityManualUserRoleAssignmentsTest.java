/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.module.community;

import com.customreport.common.BizException;
import com.customreport.common.contract.ManualUserRoleAssignments;
import com.customreport.module.permission.service.PermissionVersionService;
import com.customreport.module.user.entity.SysRole;
import com.customreport.module.user.entity.SysUserRole;
import com.customreport.module.user.mapper.SysRoleMapper;
import com.customreport.module.user.mapper.SysUserMapper;
import com.customreport.module.user.mapper.SysUserRoleMapper;
import com.customreport.module.user.service.UserAuthorizationService;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class CommunityManualUserRoleAssignmentsTest {
    private final SysUserMapper users = mock(SysUserMapper.class);
    private final SysRoleMapper roles = mock(SysRoleMapper.class);
    private final SysUserRoleMapper relations = mock(SysUserRoleMapper.class);
    private final PermissionVersionService versions = mock(PermissionVersionService.class);
    private final UserAuthorizationService authorization = new UserAuthorizationService(users, relations, roles, versions);

    private ManualUserRoleAssignments assignments() {
        return new CommunityManualUserRoleAssignments(authorization);
    }

    @Test
    void replacesOnlyLocalRolesAndInvalidatesSessionsOnce() throws Exception {
        var role = new SysRole();
        role.setId(17L);
        when(roles.selectBatchIds(Set.of(17L))).thenReturn(List.of(role));
        when(relations.selectByUserId(23L)).thenReturn(List.of());

        assertThat(assignments().replaceManualRoles(23L, List.of(17L, 17L))).isTrue();

        var order = inOrder(relations, versions);
        order.verify(relations).deleteByUserId(23L);
        order.verify(relations).insert(argThat((SysUserRole row) -> row.getUserId().equals(23L)
                && row.getRoleId().equals(17L)));
        order.verify(versions).incrementByUserId(23L);
        verifyNoMoreInteractions(versions);
    }

    @Test
    void invalidatesSessionsWhenTheRoleSetIsUnchanged() throws Exception {
        when(relations.selectByUserId(23L)).thenReturn(List.of());

        assertThat(assignments().replaceManualRoles(23L, null)).isFalse();

        verify(relations, never()).deleteByUserId(any());
        verify(relations, never()).insert(any(SysUserRole.class));
        verify(versions).incrementByUserId(23L);
    }

    @Test
    void rejectsUnknownOrNullRoleIdsBeforeChangingLocalRoles() throws Exception {
        var assignments = assignments();
        assertThatThrownBy(() -> assignments.replaceManualRoles(23L, List.of(999L)))
                .isInstanceOfSatisfying(BizException.class, error -> assertThat(error.getCode()).isEqualTo(400));
        assertThatThrownBy(() -> assignments.replaceManualRoles(23L, Arrays.asList(17L, null)))
                .isInstanceOfSatisfying(BizException.class, error -> assertThat(error.getCode()).isEqualTo(400));
        verifyNoInteractions(relations, versions);
    }

    @Test
    void prospectiveRolesAreOnlyValidatedLocalRolesWithoutWriting() throws Exception {
        var role = new SysRole();
        role.setId(17L);
        when(roles.selectBatchIds(Set.of(17L))).thenReturn(List.of(role));
        var assignments = assignments();

        assertThat(assignments.effectiveRoleIds(23L, List.of(17L, 17L))).containsExactly(17L);
        assertThat(assignments.effectiveRoleIds(23L, null)).isEmpty();
        verifyNoInteractions(relations, versions);
    }
}
