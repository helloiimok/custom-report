<template>
  <el-dialog v-model="visible" title="分享看板" width="520px" @open="loadShares">
    <div v-loading="loading">
      <el-table v-if="shares.length" :data="shares" size="small" border max-height="260">
        <el-table-column label="分享给" min-width="200">
          <template #default="{ row }"><span>{{ row.shareToName }}</span><el-tag v-if="row.shareType === 'role'" size="small" type="warning" style="margin-left:6px">角色</el-tag><el-tag v-else size="small" type="info" style="margin-left:6px">用户</el-tag></template>
        </el-table-column>
        <el-table-column label="权限" width="80"><template #default><el-tag size="small" type="success">只读</el-tag></template></el-table-column>
        <el-table-column label="操作" width="80"><template #default="{ row }"><el-button type="danger" link size="small" @click="revoke(row.id)">撤销</el-button></template></el-table-column>
      </el-table>
      <el-empty v-else description="暂未分享给任何人" />
      <div style="margin-top:16px">
        <el-radio-group v-model="shareType" size="small" style="margin-bottom:8px">
          <el-radio-button value="user">分享给用户</el-radio-button><el-radio-button value="role">分享给角色</el-radio-button>
        </el-radio-group>
        <div v-if="shareType === 'user'" style="display:flex;gap:8px">
          <el-select v-model="selectedUser" filterable remote reserve-keyword :remote-method="searchUsers" :loading="searching" value-key="id" placeholder="输入用户名或姓名搜索" style="flex:1">
            <el-option v-for="u in userOptions" :key="u.id" :label="`${u.realName} (${u.username})`" :value="u" />
          </el-select>
          <el-button type="primary" :disabled="!selectedUser" @click="addShare">添加</el-button>
        </div>
        <div v-else style="display:flex;gap:8px">
          <el-select v-model="selectedRole" filterable :loading="searching" value-key="id" placeholder="选择角色" style="flex:1">
            <el-option v-for="r in roleOptions" :key="r.id" :label="`${r.name} (${r.code})`" :value="r" />
          </el-select>
          <el-button type="primary" :disabled="!selectedRole" @click="addShare">添加</el-button>
        </div>
      </div>
      <div v-if="errorMsg" style="color:#f56c6c;margin-top:8px;font-size:13px">{{ errorMsg }}</div>
    </div>
  </el-dialog>
</template>

<script setup lang="ts">
import { ref, watch } from 'vue'
import { dashboardApi, type DashboardShareItem } from '@/api/dashboard'
import { userApi, roleApi, type UserInfo, type RoleInfo } from '@/api/user'

const props = defineProps<{ targetId: number }>()
const visible = defineModel<boolean>('visible', { default: false })
const loading = ref(false)
const shares = ref<DashboardShareItem[]>([])
const shareType = ref<'user' | 'role'>('user')
const errorMsg = ref('')
const searching = ref(false)
const selectedUser = ref<UserInfo | null>(null)
const selectedRole = ref<RoleInfo | null>(null)
const userOptions = ref<UserInfo[]>([])
const roleOptions = ref<RoleInfo[]>([])
let abortController: AbortController | null = null
watch(shareType, async value => {
  selectedUser.value = null; selectedRole.value = null; userOptions.value = []
  if (value === 'role' && !roleOptions.value.length) {
    try { roleOptions.value = ((await roleApi.list()) as any)?.data || [] } catch { roleOptions.value = [] }
  }
})
async function searchUsers(keyword: string) {
  if (!keyword.trim()) { userOptions.value = []; return }
  abortController?.abort(); abortController = new AbortController(); searching.value = true
  try { userOptions.value = ((await userApi.search(keyword.trim())) as any)?.data || [] } catch { userOptions.value = [] } finally { searching.value = false }
}
async function loadShares() {
  loading.value = true; errorMsg.value = ''
  try { shares.value = ((await dashboardApi.listShares(props.targetId)) as any)?.data || [] } catch { shares.value = []; errorMsg.value = '加载分享列表失败' } finally { loading.value = false }
}
async function addShare() {
  const target = shareType.value === 'user' ? selectedUser.value?.id : selectedRole.value?.id
  if (!target) return
  try { await dashboardApi.share(props.targetId, { shareType: shareType.value, shareToId: target, permission: 'READ' }); await loadShares() } catch { errorMsg.value = '添加分享失败' }
}
async function revoke(id: number) {
  try { await dashboardApi.revokeShare(props.targetId, id); await loadShares() } catch { errorMsg.value = '撤销分享失败' }
}
</script>
