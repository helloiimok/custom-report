<!--
  Copyright (C) 2026 CustomReport Authors
  SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
-->
<template>
  <div class="page">
    <el-tabs v-model="activeTab" class="admin-tabs" @tab-change="onTabChange">
      <el-tab-pane label="用户" name="users">
        <div class="toolbar">
          <el-input
            v-model="userQuery.keyword"
            class="filter-keyword"
            placeholder="用户名、姓名、邮箱或手机号"
            clearable
            @keyup.enter="reloadUsers"
          >
            <template #prefix><el-icon><Search /></el-icon></template>
          </el-input>
          <el-tree-select
            v-model="userQuery.deptId"
            class="filter-department"
            :data="departmentOptions"
            :props="departmentTreeProps"
            node-key="id"
            check-strictly
            clearable
            placeholder="全部部门"
          />
          <el-select v-model="userQuery.status" class="filter-status" clearable placeholder="全部状态">
            <el-option label="启用" :value="1" />
            <el-option label="禁用" :value="0" />
          </el-select>
          <el-button @click="reloadUsers">查询</el-button>
          <el-button @click="resetUserFilters">
            <el-icon><Refresh /></el-icon>
            <span>重置</span>
          </el-button>
          <el-button type="primary" @click="openUserCreate">
            <el-icon><Plus /></el-icon>
            <span>创建用户</span>
          </el-button>
        </div>

        <el-table :data="users" v-loading="userLoading" border stripe class="data-table">
          <el-table-column prop="username" label="用户名" min-width="135" show-overflow-tooltip />
          <el-table-column prop="realName" label="姓名" min-width="110" show-overflow-tooltip />
          <el-table-column prop="deptName" label="部门" min-width="120" show-overflow-tooltip>
            <template #default="{ row }">{{ row.deptName || '-' }}</template>
          </el-table-column>
          <el-table-column label="角色" min-width="180">
            <template #default="{ row }">
              <div class="tag-list">
                <el-tag v-for="role in row.roles" :key="role.id" size="small" effect="plain">
                  {{ role.name }}
                </el-tag>
                <span v-if="!row.roles?.length" class="muted">未分配</span>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="状态" width="90">
            <template #default="{ row }">
              <el-tag :type="row.status === 1 ? 'success' : 'info'" size="small">
                {{ row.status === 1 ? '启用' : '禁用' }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="lastLoginAt" label="最后登录" min-width="165">
            <template #default="{ row }">{{ formatDateTime(row.lastLoginAt) }}</template>
          </el-table-column>
          <el-table-column label="操作" width="294" fixed="right">
            <template #default="{ row }">
              <el-button link type="primary" @click="openUserEdit(row as AdminUser)">编辑</el-button>
              <el-button link type="primary" @click="openRoleAssignment(row as AdminUser)">角色</el-button>
              <el-button link type="primary" @click="resetUserPassword(row as AdminUser)">重置密码</el-button>
              <el-button
                link
                :type="row.status === 1 ? 'danger' : 'success'"
                :disabled="row.id === currentUserId && row.status === 1"
                @click="toggleUserStatus(row as AdminUser)"
              >
                {{ row.status === 1 ? '禁用' : '启用' }}
              </el-button>
            </template>
          </el-table-column>
          <template #empty>
            <el-empty description="暂无用户" :image-size="72" />
          </template>
        </el-table>

        <el-pagination
          v-model:current-page="userPage.pageNum"
          v-model:page-size="userPage.pageSize"
          :total="userPage.total"
          :page-sizes="[10, 20, 50, 100]"
          layout="total, sizes, prev, pager, next"
          class="pagination"
          @current-change="reloadUsers"
          @size-change="onUserPageSizeChange"
        />
      </el-tab-pane>

      <el-tab-pane label="角色" name="roles">
        <div class="toolbar">
          <el-input
            v-model="roleQuery.keyword"
            class="filter-keyword"
            placeholder="角色编码或名称"
            clearable
            @keyup.enter="reloadRoles"
          >
            <template #prefix><el-icon><Search /></el-icon></template>
          </el-input>
          <el-button @click="reloadRoles">查询</el-button>
          <el-button @click="resetRoleFilters">
            <el-icon><Refresh /></el-icon>
            <span>重置</span>
          </el-button>
          <el-button type="primary" @click="openRoleCreate">
            <el-icon><Plus /></el-icon>
            <span>创建角色</span>
          </el-button>
        </div>

        <el-table :data="roles" v-loading="roleLoading" border stripe class="data-table">
          <el-table-column prop="code" label="角色编码" min-width="170" show-overflow-tooltip />
          <el-table-column prop="name" label="角色名称" min-width="150" show-overflow-tooltip />
          <el-table-column prop="description" label="说明" min-width="230" show-overflow-tooltip>
            <template #default="{ row }">{{ row.description || '-' }}</template>
          </el-table-column>
          <el-table-column prop="userCount" label="用户数" width="90" align="right" />
          <el-table-column label="类型" width="90">
            <template #default="{ row }">
              <el-tag :type="row.builtIn ? 'warning' : 'info'" size="small" effect="plain">
                {{ row.builtIn ? '内置' : '自定义' }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="150" fixed="right">
            <template #default="{ row }">
              <el-button link type="primary" @click="openRoleEdit(row as AdminRole)">编辑</el-button>
              <el-button
                v-if="!row.builtIn"
                link
                type="danger"
                @click="removeRole(row as AdminRole)"
              >删除</el-button>
            </template>
          </el-table-column>
          <template #empty>
            <el-empty description="暂无角色" :image-size="72" />
          </template>
        </el-table>

        <el-pagination
          v-model:current-page="rolePage.pageNum"
          v-model:page-size="rolePage.pageSize"
          :total="rolePage.total"
          :page-sizes="[10, 20, 50, 100]"
          layout="total, sizes, prev, pager, next"
          class="pagination"
          @current-change="reloadRoles"
          @size-change="onRolePageSizeChange"
        />
      </el-tab-pane>

      <el-tab-pane label="部门" name="departments">
        <div class="toolbar">
          <el-button @click="reloadDepartments">
            <el-icon><Refresh /></el-icon>
            <span>刷新</span>
          </el-button>
          <el-button type="primary" @click="openDepartmentCreate(null)">
            <el-icon><Plus /></el-icon>
            <span>新增顶级部门</span>
          </el-button>
        </div>

        <div class="department-panel" v-loading="departmentLoading">
          <el-tree
            :data="departments"
            :props="departmentTreeProps"
            node-key="id"
            default-expand-all
            empty-text="暂无部门"
          >
            <template #default="{ data }">
              <div class="department-row">
                <span class="department-name">
                  <el-icon><OfficeBuilding /></el-icon>
                  <span>{{ data.name }}</span>
                  <el-tag size="small" type="info" effect="plain">{{ data.userCount }} 人</el-tag>
                </span>
                <span class="department-actions">
                  <el-button link type="primary" size="small" @click.stop="openDepartmentCreate(data)">
                    新增下级
                  </el-button>
                  <el-button link type="primary" size="small" @click.stop="openDepartmentEdit(data)">
                    编辑
                  </el-button>
                  <el-button
                    link
                    type="danger"
                    size="small"
                    :disabled="data.children?.length > 0 || data.userCount > 0"
                    @click.stop="removeDepartment(data)"
                  >删除</el-button>
                </span>
              </div>
            </template>
          </el-tree>
        </div>
      </el-tab-pane>
    </el-tabs>

    <el-dialog
      v-model="userDialogVisible"
      :title="editingUser ? '编辑用户' : '创建用户'"
      width="600px"
      destroy-on-close
    >
      <el-form ref="userFormRef" :model="userForm" :rules="userRules" label-width="92px">
        <el-form-item label="用户名" prop="username">
          <el-input v-model="userForm.username" :disabled="Boolean(editingUser)" maxlength="50" />
        </el-form-item>
        <el-form-item label="姓名" prop="realName">
          <el-input v-model="userForm.realName" maxlength="50" />
        </el-form-item>
        <el-form-item label="邮箱" prop="email">
          <el-input v-model="userForm.email" maxlength="100" />
        </el-form-item>
        <el-form-item label="手机号" prop="phone">
          <el-input v-model="userForm.phone" maxlength="20" />
        </el-form-item>
        <el-form-item label="部门" prop="deptId">
          <el-tree-select
            v-model="userForm.deptId"
            :data="departmentOptions"
            :props="departmentTreeProps"
            node-key="id"
            check-strictly
            placeholder="请选择部门"
            style="width:100%"
          />
        </el-form-item>
        <el-form-item v-if="!editingUser" label="角色">
          <el-select v-model="userForm.roleIds" multiple clearable placeholder="可暂不分配" style="width:100%">
            <el-option
              v-for="role in roleOptions"
              :key="role.id"
              :label="`${role.name} (${role.code})`"
              :value="role.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item v-if="!editingUser" label="状态">
          <el-radio-group v-model="userForm.status">
            <el-radio :value="1">启用</el-radio>
            <el-radio :value="0">禁用</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-alert
          v-if="!editingUser"
          type="info"
          :closable="false"
          show-icon
          title="系统会生成一次性临时密码，用户首次登录必须修改密码。"
        />
      </el-form>
      <template #footer>
        <el-button @click="userDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="userSaving" @click="saveUser">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="roleDialogVisible" :title="editingRole ? '编辑角色' : '创建角色'" width="520px">
      <el-form ref="roleFormRef" :model="roleForm" :rules="roleRules" label-width="88px">
        <el-form-item label="角色编码" prop="code">
          <el-input
            v-model="roleForm.code"
            :disabled="Boolean(editingRole?.builtIn)"
            maxlength="50"
            placeholder="例如 DATA_STEWARD"
          />
        </el-form-item>
        <el-form-item label="角色名称" prop="name">
          <el-input v-model="roleForm.name" maxlength="50" />
        </el-form-item>
        <el-form-item label="说明" prop="description">
          <el-input v-model="roleForm.description" type="textarea" :rows="3" maxlength="200" show-word-limit />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="roleDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="roleSaving" @click="saveRole">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="roleAssignmentVisible" title="分配角色" width="520px">
      <p class="dialog-subject">{{ assignmentUser?.realName }}（{{ assignmentUser?.username }}）</p>
      <el-select v-model="assignedRoleIds" multiple clearable placeholder="不分配角色" style="width:100%">
        <el-option
          v-for="role in roleOptions"
          :key="role.id"
          :label="`${role.name} (${role.code})`"
          :value="role.id"
        />
      </el-select>
      <template #footer>
        <el-button @click="roleAssignmentVisible = false">取消</el-button>
        <el-button type="primary" :loading="roleAssigning" @click="saveRoleAssignment">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="departmentDialogVisible"
      :title="editingDepartment ? '编辑部门' : '新增部门'"
      width="500px"
    >
      <el-form ref="departmentFormRef" :model="departmentForm" :rules="departmentRules" label-width="88px">
        <el-form-item label="上级部门">
          <el-tree-select
            v-model="departmentForm.parentId"
            :data="departmentOptions"
            :props="departmentTreeProps"
            node-key="id"
            check-strictly
            clearable
            placeholder="顶级部门"
            style="width:100%"
          />
        </el-form-item>
        <el-form-item label="部门名称" prop="name">
          <el-input v-model="departmentForm.name" maxlength="100" />
        </el-form-item>
        <el-form-item label="排序">
          <el-input-number v-model="departmentForm.sortOrder" :min="0" :max="9999" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="departmentDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="departmentSaving" @click="saveDepartment">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="temporaryPasswordVisible"
      title="一次性临时密码"
      width="520px"
      :close-on-click-modal="false"
      :close-on-press-escape="false"
      @closed="clearTemporaryPassword"
    >
      <el-alert
        type="warning"
        :closable="false"
        show-icon
        title="关闭后无法再次查看。请通过安全渠道交给用户，不要写入日志或公开文档。"
      />
      <p class="dialog-subject">{{ temporaryPasswordUser }}</p>
      <el-input :model-value="temporaryPassword" readonly class="password-output">
        <template #append>
          <el-button @click="copyTemporaryPassword">复制</el-button>
        </template>
      </el-input>
      <template #footer>
        <el-button type="primary" @click="temporaryPasswordVisible = false">我已安全保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { OfficeBuilding, Plus, Refresh, Search } from '@element-plus/icons-vue'
import {
  adminDepartmentApi,
  adminRoleApi,
  adminUserApi,
  type AdminRole,
  type AdminUser,
  type DepartmentNode,
  type DepartmentPayload,
  type RolePayload,
  type UserCreatePayload,
  type UserUpdatePayload
} from '@/api/admin'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const currentUserId = computed(() => auth.user?.userId)
const activeTab = ref('users')
const departmentTreeProps = { label: 'name', children: 'children' }

const users = ref<AdminUser[]>([])
const userLoading = ref(false)
const userPage = reactive({ pageNum: 1, pageSize: 20, total: 0 })
const userQuery = reactive<{ keyword: string; deptId?: number; status?: number }>({
  keyword: '',
  deptId: undefined,
  status: undefined
})

const roles = ref<AdminRole[]>([])
const roleOptions = ref<AdminRole[]>([])
const roleLoading = ref(false)
const rolePage = reactive({ pageNum: 1, pageSize: 20, total: 0 })
const roleQuery = reactive({ keyword: '' })

const departments = ref<DepartmentNode[]>([])
const departmentLoading = ref(false)

const userDialogVisible = ref(false)
const userSaving = ref(false)
const editingUser = ref<AdminUser | null>(null)
const userFormRef = ref<FormInstance>()
const userForm = reactive<UserCreatePayload>({
  username: '',
  realName: '',
  email: '',
  phone: '',
  deptId: 0,
  status: 1,
  roleIds: []
})
const userRules: FormRules = {
  username: [
    { required: true, message: '请输入用户名', trigger: 'blur' },
    { pattern: /^[A-Za-z0-9_.-]+$/, message: '只能包含字母、数字、下划线、点和短横线', trigger: 'blur' }
  ],
  realName: [{ required: true, message: '请输入姓名', trigger: 'blur' }],
  email: [{ type: 'email', message: '邮箱格式不正确', trigger: 'blur' }],
  deptId: [{ required: true, message: '请选择部门', trigger: 'change' }]
}

const roleDialogVisible = ref(false)
const roleSaving = ref(false)
const editingRole = ref<AdminRole | null>(null)
const roleFormRef = ref<FormInstance>()
const roleForm = reactive<RolePayload>({ code: '', name: '', description: '' })
const roleRules: FormRules = {
  code: [
    { required: true, message: '请输入角色编码', trigger: 'blur' },
    {
      pattern: /^[A-Z][A-Z0-9_]*$/,
      message: '只能包含大写字母、数字和下划线，且以字母开头',
      trigger: 'blur'
    }
  ],
  name: [{ required: true, message: '请输入角色名称', trigger: 'blur' }]
}

const roleAssignmentVisible = ref(false)
const roleAssigning = ref(false)
const assignmentUser = ref<AdminUser | null>(null)
const assignedRoleIds = ref<number[]>([])

const departmentDialogVisible = ref(false)
const departmentSaving = ref(false)
const editingDepartment = ref<DepartmentNode | null>(null)
const departmentFormRef = ref<FormInstance>()
const departmentForm = reactive<DepartmentPayload>({ parentId: 0, name: '', sortOrder: 0 })
const departmentRules: FormRules = {
  name: [{ required: true, message: '请输入部门名称', trigger: 'blur' }]
}

const temporaryPasswordVisible = ref(false)
const temporaryPassword = ref('')
const temporaryPasswordUser = ref('')

const departmentOptions = computed(() => [
  {
    id: 0,
    parentId: -1,
    name: '顶级部门',
    sortOrder: 0,
    userCount: 0,
    disabled: true,
    children: departments.value
  }
])

async function reloadUsers() {
  userLoading.value = true
  try {
    const resp: any = await adminUserApi.page({
      pageNum: userPage.pageNum,
      pageSize: userPage.pageSize,
      keyword: userQuery.keyword.trim() || undefined,
      deptId: userQuery.deptId || undefined,
      status: userQuery.status
    })
    users.value = resp.data.records || []
    userPage.total = resp.data.total || 0
  } catch {
    users.value = []
  } finally {
    userLoading.value = false
  }
}

async function reloadRoles() {
  roleLoading.value = true
  try {
    const resp: any = await adminRoleApi.page({
      pageNum: rolePage.pageNum,
      pageSize: rolePage.pageSize,
      keyword: roleQuery.keyword.trim() || undefined
    })
    roles.value = resp.data.records || []
    rolePage.total = resp.data.total || 0
  } catch {
    roles.value = []
  } finally {
    roleLoading.value = false
  }
}

async function reloadRoleOptions() {
  try {
    const resp: any = await adminRoleApi.options()
    roleOptions.value = resp.data || []
  } catch {
    roleOptions.value = []
  }
}

async function reloadDepartments() {
  departmentLoading.value = true
  try {
    const resp: any = await adminDepartmentApi.tree()
    departments.value = resp.data || []
  } catch {
    departments.value = []
  } finally {
    departmentLoading.value = false
  }
}

function resetUserFilters() {
  userQuery.keyword = ''
  userQuery.deptId = undefined
  userQuery.status = undefined
  userPage.pageNum = 1
  reloadUsers()
}

function resetRoleFilters() {
  roleQuery.keyword = ''
  rolePage.pageNum = 1
  reloadRoles()
}

function onUserPageSizeChange() {
  userPage.pageNum = 1
  reloadUsers()
}

function onRolePageSizeChange() {
  rolePage.pageNum = 1
  reloadRoles()
}

function firstDepartmentId(nodes: DepartmentNode[] = departments.value): number {
  for (const node of nodes) {
    if (node.id) return node.id
    const childId = firstDepartmentId(node.children || [])
    if (childId) return childId
  }
  return 0
}

function openUserCreate() {
  if (!departments.value.length) {
    ElMessage.warning('请先创建部门')
    activeTab.value = 'departments'
    return
  }
  editingUser.value = null
  Object.assign(userForm, {
    username: '',
    realName: '',
    email: '',
    phone: '',
    deptId: firstDepartmentId(),
    status: 1,
    roleIds: []
  })
  userDialogVisible.value = true
}

function openUserEdit(row: AdminUser) {
  editingUser.value = row
  Object.assign(userForm, {
    username: row.username,
    realName: row.realName,
    email: row.email || '',
    phone: row.phone || '',
    deptId: row.deptId,
    status: row.status,
    roleIds: []
  })
  userDialogVisible.value = true
}

async function saveUser() {
  if (!userFormRef.value) return
  const valid = await userFormRef.value.validate().catch(() => false)
  if (!valid) return
  userSaving.value = true
  try {
    if (editingUser.value) {
      const payload: UserUpdatePayload = {
        realName: userForm.realName.trim(),
        email: userForm.email?.trim() || undefined,
        phone: userForm.phone?.trim() || undefined,
        deptId: userForm.deptId
      }
      await adminUserApi.update(editingUser.value.id, payload)
      ElMessage.success('用户资料已更新')
    } else {
      const resp: any = await adminUserApi.create({
        ...userForm,
        username: userForm.username.trim(),
        realName: userForm.realName.trim(),
        email: userForm.email?.trim() || undefined,
        phone: userForm.phone?.trim() || undefined
      })
      showTemporaryPassword(userForm.username.trim(), resp.data.temporaryPassword)
    }
    userDialogVisible.value = false
    await Promise.all([reloadUsers(), reloadRoleOptions()])
  } catch {
    // 请求拦截器负责展示业务错误。
  } finally {
    userSaving.value = false
  }
}

function openRoleAssignment(row: AdminUser) {
  assignmentUser.value = row
  assignedRoleIds.value = (row.roles || []).map((role) => role.id)
  roleAssignmentVisible.value = true
}

async function saveRoleAssignment() {
  if (!assignmentUser.value) return
  roleAssigning.value = true
  try {
    await adminUserApi.assignRoles(assignmentUser.value.id, assignedRoleIds.value)
    ElMessage.success('角色已更新')
    roleAssignmentVisible.value = false
    await Promise.all([reloadUsers(), reloadRoleOptions()])
  } catch {
    // 请求拦截器负责展示业务错误。
  } finally {
    roleAssigning.value = false
  }
}

async function toggleUserStatus(row: AdminUser) {
  const nextStatus = row.status === 1 ? 0 : 1
  const action = nextStatus === 1 ? '启用' : '禁用'
  await ElMessageBox.confirm(`确定${action}用户「${row.realName}」？`, '账号状态', {
    type: nextStatus === 1 ? 'info' : 'warning'
  })
  try {
    await adminUserApi.updateStatus(row.id, nextStatus)
    ElMessage.success(`用户已${action}`)
    reloadUsers()
  } catch {
    // 请求拦截器负责展示业务错误。
  }
}

async function resetUserPassword(row: AdminUser) {
  await ElMessageBox.confirm(
    `确定重置「${row.realName}」的密码？该用户当前登录会话将立即失效。`,
    '重置密码',
    { type: 'warning' }
  )
  try {
    const resp: any = await adminUserApi.resetPassword(row.id)
    showTemporaryPassword(`${row.realName}（${row.username}）`, resp.data.temporaryPassword)
    reloadUsers()
  } catch {
    // 请求拦截器负责展示业务错误。
  }
}

function showTemporaryPassword(subject: string, password: string) {
  temporaryPasswordUser.value = subject
  temporaryPassword.value = password
  temporaryPasswordVisible.value = true
}

function clearTemporaryPassword() {
  temporaryPassword.value = ''
  temporaryPasswordUser.value = ''
}

async function copyTemporaryPassword() {
  if (!temporaryPassword.value) return
  try {
    await navigator.clipboard.writeText(temporaryPassword.value)
    ElMessage.success('临时密码已复制')
  } catch {
    ElMessage.warning('浏览器未允许自动复制，请手动选择后复制')
  }
}

function openRoleCreate() {
  editingRole.value = null
  Object.assign(roleForm, { code: '', name: '', description: '' })
  roleDialogVisible.value = true
}

async function openRoleEdit(row: AdminRole) {
  try {
    const resp: any = await adminRoleApi.get(row.id)
    editingRole.value = resp.data
    Object.assign(roleForm, {
      code: resp.data.code,
      name: resp.data.name,
      description: resp.data.description || ''
    })
    roleDialogVisible.value = true
  } catch {
    // 请求拦截器负责展示业务错误。
  }
}

async function saveRole() {
  if (!roleFormRef.value) return
  const valid = await roleFormRef.value.validate().catch(() => false)
  if (!valid) return
  roleSaving.value = true
  try {
    const payload: RolePayload = {
      code: roleForm.code.trim().toUpperCase(),
      name: roleForm.name.trim(),
      description: roleForm.description?.trim() || undefined
    }
    if (editingRole.value) {
      await adminRoleApi.update(editingRole.value.id, payload)
      ElMessage.success('角色已更新')
    } else {
      await adminRoleApi.create(payload)
      ElMessage.success('角色已创建')
    }
    roleDialogVisible.value = false
    await Promise.all([reloadRoles(), reloadRoleOptions()])
  } catch {
    // 请求拦截器负责展示业务错误。
  } finally {
    roleSaving.value = false
  }
}

async function removeRole(row: AdminRole) {
  await ElMessageBox.confirm(
    `确定删除角色「${row.name}」？该角色在用户、报表和数据集上的关联会被清理。`,
    '删除角色',
    { type: 'warning', confirmButtonText: '删除' }
  )
  try {
    await adminRoleApi.remove(row.id)
    ElMessage.success('角色已删除')
    await Promise.all([reloadRoles(), reloadRoleOptions(), reloadUsers()])
  } catch {
    // 请求拦截器负责展示业务错误。
  }
}

function openDepartmentCreate(parent: DepartmentNode | null) {
  editingDepartment.value = null
  Object.assign(departmentForm, {
    parentId: parent?.id || 0,
    name: '',
    sortOrder: 0
  })
  departmentDialogVisible.value = true
}

function openDepartmentEdit(row: DepartmentNode) {
  editingDepartment.value = row
  Object.assign(departmentForm, {
    parentId: row.parentId || 0,
    name: row.name,
    sortOrder: row.sortOrder || 0
  })
  departmentDialogVisible.value = true
}

async function saveDepartment() {
  if (!departmentFormRef.value) return
  const valid = await departmentFormRef.value.validate().catch(() => false)
  if (!valid) return
  departmentSaving.value = true
  try {
    const payload: DepartmentPayload = {
      parentId: departmentForm.parentId || 0,
      name: departmentForm.name.trim(),
      sortOrder: departmentForm.sortOrder || 0
    }
    if (editingDepartment.value) {
      await adminDepartmentApi.update(editingDepartment.value.id, payload)
      ElMessage.success('部门已更新')
    } else {
      await adminDepartmentApi.create(payload)
      ElMessage.success('部门已创建')
    }
    departmentDialogVisible.value = false
    await Promise.all([reloadDepartments(), reloadUsers()])
  } catch {
    // 请求拦截器负责展示业务错误。
  } finally {
    departmentSaving.value = false
  }
}

async function removeDepartment(row: DepartmentNode) {
  await ElMessageBox.confirm(`确定删除部门「${row.name}」？`, '删除部门', {
    type: 'warning',
    confirmButtonText: '删除'
  })
  try {
    await adminDepartmentApi.remove(row.id)
    ElMessage.success('部门已删除')
    await Promise.all([reloadDepartments(), reloadUsers()])
  } catch {
    // 请求拦截器负责展示业务错误。
  }
}

function formatDateTime(value?: string) {
  if (!value) return '-'
  return value.replace('T', ' ').slice(0, 19)
}

function onTabChange(name: string | number) {
  if (name === 'users') {
    if (!users.value.length) reloadUsers()
  } else if (name === 'roles') {
    reloadRoles()
    reloadRoleOptions()
  } else if (name === 'departments') {
    reloadDepartments()
  }
}

onMounted(async () => {
  await Promise.all([reloadDepartments(), reloadRoleOptions(), reloadUsers()])
})
</script>

<style scoped>
.admin-tabs :deep(.el-tabs__header) {
  margin-bottom: 16px;
}
.toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-bottom: 12px;
}
.toolbar .el-button + .el-button {
  margin-left: 0;
}
.filter-keyword {
  width: 280px;
}
.filter-department {
  width: 190px;
}
.filter-status {
  width: 130px;
}
.data-table {
  width: 100%;
}
.tag-list {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
}
.muted {
  color: #909399;
}
.pagination {
  justify-content: flex-end;
  margin-top: 12px;
}
.department-panel {
  min-height: 240px;
  padding: 10px 12px;
  border: 1px solid #e4e7ed;
  border-radius: 4px;
  background: #fff;
}
.department-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  width: 100%;
  min-width: 0;
  padding-right: 8px;
}
.department-name {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}
.department-name > span {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.department-actions {
  display: flex;
  flex-shrink: 0;
  align-items: center;
}
.department-actions .el-button + .el-button {
  margin-left: 6px;
}
.dialog-subject {
  margin: 14px 0 8px;
  color: #606266;
  font-weight: 600;
}
.password-output {
  margin-top: 4px;
}
.password-output :deep(input) {
  font-family: ui-monospace, Menlo, Consolas, monospace;
  letter-spacing: 0;
}
@media (max-width: 760px) {
  .filter-keyword,
  .filter-department,
  .filter-status {
    width: 100%;
  }
  .department-row {
    align-items: flex-start;
    flex-direction: column;
    gap: 4px;
  }
  .department-actions {
    padding-left: 24px;
  }
}
</style>
