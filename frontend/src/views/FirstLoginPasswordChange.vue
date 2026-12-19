<!--
  Copyright (C) 2026 CustomReport Authors
  SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
-->
<template>
  <main class="password-page">
    <section class="password-panel">
      <div class="heading">
        <div class="brand-mark">CR</div>
        <p class="eyebrow">ACCOUNT SECURITY</p>
        <h1>首次登录改密</h1>
        <p class="description">
          账号 {{ auth.user?.username || '-' }} 正在使用初始密码。完成修改后，使用新密码重新登录。
        </p>
      </div>

      <el-form label-position="top" @submit.prevent="submit">
        <el-form-item label="原密码" required>
          <el-input
            v-model="form.oldPassword"
            type="password"
            show-password
            autocomplete="current-password"
            size="large"
            placeholder="请输入当前登录密码"
          />
        </el-form-item>
        <el-form-item label="新密码" required>
          <el-input
            v-model="form.newPassword"
            type="password"
            show-password
            autocomplete="new-password"
            size="large"
            placeholder="至少12位，含大小写字母、数字和特殊字符"
          />
        </el-form-item>
        <el-form-item label="确认新密码" required>
          <el-input
            v-model="form.confirmPassword"
            type="password"
            show-password
            autocomplete="new-password"
            size="large"
            placeholder="再次输入新密码"
            @keyup.enter="submit"
          />
        </el-form-item>
        <div class="actions">
          <el-button :disabled="submitting" @click="exit">退出登录</el-button>
          <el-button type="primary" :loading="submitting" @click="submit">确认修改</el-button>
        </div>
      </el-form>

      <p class="policy">密码长度至少 12 位，必须包含大写字母、小写字母、数字和特殊字符。</p>
    </section>
  </main>
</template>

<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { authApi } from '@/api/auth'
import { useAuthStore } from '@/stores/auth'

const router = useRouter()
const auth = useAuthStore()
const submitting = ref(false)
const form = reactive({
  oldPassword: '',
  newPassword: '',
  confirmPassword: ''
})

function validate() {
  if (!form.oldPassword || !form.newPassword || !form.confirmPassword) {
    ElMessage.warning('请填写完整')
    return false
  }
  if (form.newPassword !== form.confirmPassword) {
    ElMessage.warning('两次输入的新密码不一致')
    return false
  }
  if (form.newPassword.length < 12
      || !/[A-Z]/.test(form.newPassword)
      || !/[a-z]/.test(form.newPassword)
      || !/\d/.test(form.newPassword)
      || !/[^A-Za-z0-9]/.test(form.newPassword)) {
    ElMessage.warning('新密码至少12位，且包含大写字母、小写字母、数字和特殊字符')
    return false
  }
  return true
}

async function submit() {
  if (submitting.value || !validate()) return
  submitting.value = true
  try {
    await authApi.changePassword({
      oldPassword: form.oldPassword,
      newPassword: form.newPassword
    })
    auth.clearSession()
    ElMessage.success('密码已修改，请使用新密码重新登录')
    await router.replace('/login')
  } catch {
    // The shared request interceptor displays the server error.
  } finally {
    submitting.value = false
  }
}

async function exit() {
  await auth.logout()
  await router.replace('/login')
}
</script>

<style scoped>
.password-page {
  min-height: 100vh;
  display: grid;
  place-items: center;
  padding: 24px;
  background:
    linear-gradient(rgba(10, 30, 48, 0.94), rgba(10, 30, 48, 0.96)),
    repeating-linear-gradient(90deg, transparent 0 71px, rgba(255,255,255,.05) 71px 72px),
    repeating-linear-gradient(0deg, transparent 0 71px, rgba(255,255,255,.05) 71px 72px),
    #0a1e30;
}
.password-panel {
  width: min(480px, 100%);
  padding: 36px 40px 32px;
  background: #fff;
  border: 1px solid #d8e1e8;
  border-radius: 8px;
  box-shadow: 0 22px 60px rgba(0, 0, 0, .28);
}
.heading {
  margin-bottom: 28px;
}
.brand-mark {
  width: 42px;
  height: 42px;
  display: grid;
  place-items: center;
  margin-bottom: 24px;
  color: #153a54;
  border: 1px solid #7f9db1;
  border-radius: 4px;
  font-size: 15px;
  font-weight: 700;
}
.eyebrow {
  margin: 0 0 8px;
  color: #537a95;
  font-size: 11px;
  font-weight: 600;
  letter-spacing: 1.3px;
}
h1 {
  margin: 0;
  color: #172b3a;
  font-size: 27px;
  letter-spacing: 0;
}
.description {
  margin: 12px 0 0;
  color: #5c6f7c;
  line-height: 1.7;
}
.actions {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
  margin-top: 8px;
}
.policy {
  margin: 24px 0 0;
  padding-top: 18px;
  color: #7b8b96;
  border-top: 1px solid #e6ebef;
  font-size: 12px;
  line-height: 1.7;
}
@media (max-width: 520px) {
  .password-page {
    padding: 16px;
  }
  .password-panel {
    padding: 28px 22px 24px;
  }
  .actions {
    flex-direction: column-reverse;
  }
  .actions :deep(.el-button) {
    width: 100%;
    margin-left: 0;
  }
}
</style>
