<template>
  <el-container class="layout" :class="{ 'mobile-shell': isMobile }">
    <el-aside :width="sidebarWidth" class="aside" :class="{ collapsed: sidebarCollapsed }">
      <div class="logo"><span>{{ sidebarCollapsed ? '报' : '报表平台' }}</span></div>
      <el-menu :default-active="activeMenu" :collapse="sidebarCollapsed" router class="menu">
        <MenuNode v-for="item in menus.items" :key="item.id" :item="item" />
      </el-menu>
    </el-aside>
    <el-container class="main-shell">
      <el-header class="header">
        <div class="header-left">
          <el-button link class="collapse-btn" title="切换菜单" aria-label="切换菜单" @click="toggleSidebar">
            <el-icon :size="18"><Expand v-if="sidebarCollapsed" /><Fold v-else /></el-icon>
          </el-button>
          <span class="title">{{ route.meta.title || '' }}</span>
        </div>
        <div class="header-right">
          <el-badge :value="unread" :max="99" :hidden="unread === 0" class="bell">
            <el-icon class="bell-icon" :size="20" @click="goMessages"><Bell /></el-icon>
          </el-badge>
          <el-dropdown @command="onCommand">
            <span class="user">{{ auth.user?.realName || auth.user?.username }}<el-icon><ArrowDown /></el-icon></span>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item v-if="canChangePassword" command="change-password">修改密码</el-dropdown-item>
                <el-dropdown-item command="logout">退出登录</el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
      </el-header>
      <el-main><router-view /></el-main>
    </el-container>
    <el-dialog v-model="changePasswordDialogVisible" title="修改密码" width="460px">
      <el-form label-width="88px" @submit.prevent="doChangePassword">
        <el-form-item label="原密码" required><el-input v-model="cpForm.oldPassword" type="password" show-password /></el-form-item>
        <el-form-item label="新密码" required><el-input v-model="cpForm.newPassword" type="password" show-password /></el-form-item>
        <el-form-item label="确认密码" required><el-input v-model="cpForm.confirmPassword" type="password" show-password /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="changePasswordDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="savingPassword" @click="doChangePassword">确认修改</el-button>
      </template>
    </el-dialog>
  </el-container>
</template>

<script setup lang="ts">
import { reactive, ref, computed, onMounted, onUnmounted, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { ArrowDown, Bell, Expand, Fold } from '@element-plus/icons-vue'
import { useAuthStore } from '@/stores/auth'
import { useMenuStore } from '@/stores/community/menus'
import CommunityMenuNode from '@/components/community/MenuNode.vue'
import { messageApi } from '@/api/message'
import { authApi } from '@/api/auth'
import { storage } from '@/utils/storage'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const menus = useMenuStore()
const sidebarCollapsed = ref(storage.getSidebarCollapsed())
const sidebarWidth = computed(() => sidebarCollapsed.value ? '64px' : '220px')
const isMobile = ref(false)
const activeMenu = computed(() => {
  const path = route.path
  return path.startsWith('/dashboards/') ? '/dashboards'
    : path.startsWith('/reports/execute/') ? '/my-reports' : path
})
const unread = ref(0)
const changePasswordDialogVisible = ref(false)
const savingPassword = ref(false)
const cpForm = reactive({ oldPassword: '', newPassword: '', confirmPassword: '' })
const forcedPasswordChange = computed(() => Boolean(auth.user?.mustChangePassword))
const canChangePassword = computed(() => !auth.user?.authSource || auth.user.authSource === 'PASSWORD')

watch(forcedPasswordChange, forced => { if (forced) changePasswordDialogVisible.value = true }, { immediate: true })
function toggleSidebar() {
  sidebarCollapsed.value = !sidebarCollapsed.value
  storage.setSidebarCollapsed(sidebarCollapsed.value)
}
function goMessages() { router.push('/messages') }
async function refreshUnread() {
  try { unread.value = (await messageApi.unreadCount()).data?.unread || 0 } catch { /* 静默 */ }
}
function onCommand(command: string) {
  if (command === 'change-password') changePasswordDialogVisible.value = true
  if (command === 'logout') void logout()
}
async function logout() {
  await auth.logout()
  await router.push('/login')
}
async function doChangePassword() {
  if (!cpForm.oldPassword || cpForm.newPassword.length < 12 || cpForm.newPassword !== cpForm.confirmPassword) {
    ElMessage.warning('请检查密码输入')
    return
  }
  savingPassword.value = true
  try {
    await authApi.changePassword({ oldPassword: cpForm.oldPassword, newPassword: cpForm.newPassword })
    ElMessage.success('密码修改成功')
    cpForm.oldPassword = ''; cpForm.newPassword = ''; cpForm.confirmPassword = ''
    changePasswordDialogVisible.value = false
    if (forcedPasswordChange.value) await router.push('/home')
  } finally { savingPassword.value = false }
}
function syncResponsiveShell() { isMobile.value = window.innerWidth <= 760 }
onMounted(() => { syncResponsiveShell(); window.addEventListener('resize', syncResponsiveShell); void refreshUnread() })
onUnmounted(() => window.removeEventListener('resize', syncResponsiveShell))
</script>
