<!--
  Copyright (C) 2026 CustomReport Authors
  SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
-->
<template>
  <div class="login-page" data-testid="login-ready">
    <div class="login-panel">
      <section class="brand-panel">
        <div class="brand-mark">CR</div>
        <div>
          <p class="eyebrow">CUSTOM REPORT</p>
          <h1 class="brand-title">动态报表平台</h1>
          <p class="brand-copy">企业级数据查询、报表设计与分析协作平台</p>
        </div>
        <div class="brand-meta">
          <span>租户隔离</span>
          <span>精细权限</span>
          <span>运营审计</span>
        </div>
      </section>
      <section class="form-panel">
        <div class="form-heading">
          <p class="eyebrow">ACCOUNT ACCESS</p>
          <h2 class="title">账号登录</h2>
          <p class="subtitle">{{ tenantRequired ? '使用租户编码和账号进入工作台' : '使用账号进入工作台' }}</p>
        </div>
        <el-form ref="formRef" :model="form" :rules="rules" label-position="top" @submit.prevent="onSubmit">
          <el-form-item v-if="tenantRequired" label="租户编码" prop="tenantCode">
            <el-input v-model="form.tenantCode" placeholder="例如 default" prefix-icon="OfficeBuilding" size="large" />
          </el-form-item>
          <el-form-item label="用户名" prop="username">
            <el-input v-model="form.username" placeholder="请输入用户名" prefix-icon="User" size="large" />
          </el-form-item>
          <el-form-item label="密码" prop="password">
            <el-input v-model="form.password" type="password" placeholder="请输入密码" prefix-icon="Lock" size="large"
              show-password @keyup.enter="onSubmit" />
          </el-form-item>
          <el-button class="login-button" type="primary" size="large" :loading="loading || optionsLoading" @click="onSubmit">
            登录工作台
          </el-button>
        </el-form>
        <p class="hint">{{ tenantRequired ? '首次登录后需按提示修改初始密码' : '无需填写租户编码，首次登录后需按提示修改初始密码' }}</p>
      </section>
    </div>
    <!-- AGPL-3.0 第 13 条：向通过网络使用本程序的用户提供源码入口 -->
    <p class="license-line">
      本软件按
      <a :href="SOURCE_URL" target="_blank" rel="noopener noreferrer">AGPL-3.0</a>
      开源 · <a :href="SOURCE_URL" target="_blank" rel="noopener noreferrer">获取源码</a>
    </p>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, computed, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import { useAuthStore } from '@/stores/auth'
import { SOURCE_URL } from '@/config/project'

const router = useRouter()
const auth = useAuthStore()
const formRef = ref<FormInstance>()
const loading = ref(false)
const optionsLoading = ref(true)
const form = reactive({ tenantCode: 'default', username: '', password: '' })
const tenantRequired = computed(() => !auth.isSingleTenant)
const rules = computed<FormRules>(() => ({
  tenantCode: tenantRequired.value ? [
    { required: true, message: '请输入租户编码', trigger: 'blur' },
    { pattern: /^[a-z][a-z0-9-]*$/, message: '租户编码只能使用小写字母、数字和短横线', trigger: 'blur' }
  ] : [],
  username: [{ required: true, message: '请输入用户名', trigger: 'blur' }],
  password: [{ required: true, message: '请输入密码', trigger: 'blur' }]
}))

onMounted(async () => {
  try {
    await auth.fetchLoginOptions()
  } catch {
    // 未取到时按平台模式展示，避免误隐藏必需字段；全局请求提示已由拦截器处理。
  } finally {
    optionsLoading.value = false
  }
})

async function onSubmit() {
  if (!formRef.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return
  loading.value = true
  try {
    const user = await auth.login(
      form.username,
      form.password,
      tenantRequired.value ? form.tenantCode.trim() : undefined
    )
    ElMessage.success('登录成功')
    router.push(user.mustChangePassword ? '/change-password' : '/home')
  } catch (e) {
    // 拦截器已弹错
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
.login-page {
  min-height: 100vh;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 20px;
  padding: 24px;
  background:
    linear-gradient(rgba(10, 30, 48, 0.88), rgba(10, 30, 48, 0.94)),
    repeating-linear-gradient(90deg, transparent 0 71px, rgba(255,255,255,.05) 71px 72px),
    repeating-linear-gradient(0deg, transparent 0 71px, rgba(255,255,255,.05) 71px 72px),
    #0a1e30;
}
.login-panel {
  display: grid;
  grid-template-columns: minmax(280px, 1fr) 420px;
  width: min(960px, 100%);
  min-height: 560px;
  overflow: hidden;
  border: 1px solid rgba(255,255,255,.14);
  border-radius: 8px;
  box-shadow: 0 22px 60px rgba(0,0,0,.28);
}
.brand-panel {
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  padding: 48px;
  color: #e8f1f8;
  background:
    radial-gradient(circle at 85% 15%, rgba(55, 142, 190, .22), transparent 32%),
    #0f2b43;
}
.brand-mark {
  width: 48px;
  height: 48px;
  display: grid;
  place-items: center;
  border: 1px solid rgba(255,255,255,.38);
  border-radius: 4px;
  font-size: 18px;
  font-weight: 700;
  letter-spacing: 1px;
}
.eyebrow {
  margin: 0 0 10px;
  font-size: 11px;
  font-weight: 600;
  letter-spacing: 1.4px;
  color: #83a9c2;
}
.brand-title {
  margin: 0;
  font-size: 34px;
  line-height: 1.25;
  letter-spacing: 0;
}
.brand-copy {
  max-width: 330px;
  margin: 16px 0 0;
  line-height: 1.8;
  color: #b9cddd;
}
.brand-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  font-size: 12px;
  color: #a8c0d2;
}
.brand-meta span {
  padding: 5px 9px;
  border: 1px solid rgba(255,255,255,.16);
  border-radius: 3px;
}
.form-panel {
  display: flex;
  flex-direction: column;
  justify-content: center;
  padding: 52px 44px;
  background: #fff;
}
.form-heading {
  margin-bottom: 24px;
}
.form-heading .eyebrow {
  color: #547388;
}
.title {
  margin: 0 0 8px;
  color: #1f2d3d;
  font-size: 26px;
  letter-spacing: 0;
}
.subtitle {
  margin: 0;
  color: #7d8b99;
  font-size: 13px;
}
.form-panel :deep(.el-form-item__label) {
  color: #3d4b59;
  font-weight: 600;
}
.login-button {
  width: 100%;
  margin-top: 8px;
}
.hint {
  text-align: center;
  color: #909399;
  font-size: 12px;
  margin: 18px 0 0;
}
.license-line {
  margin: 0;
  text-align: center;
  font-size: 12px;
  color: #9bb1c2;
}
.license-line a {
  color: #b8cbd9;
  text-decoration: underline;
  text-underline-offset: 3px;
}
.license-line a:hover {
  color: #fff;
}
@media (max-width: 760px) {
  .login-page {
    align-items: flex-start;
    padding: 20px 16px 24px;
  }
  .login-panel {
    grid-template-columns: 1fr;
    min-height: 0;
  }
  .brand-panel {
    gap: 28px;
    padding: 28px 24px;
  }
  .brand-title {
    font-size: 27px;
  }
  .brand-copy {
    margin-top: 10px;
  }
  .form-panel {
    padding: 32px 24px;
  }
}
</style>
