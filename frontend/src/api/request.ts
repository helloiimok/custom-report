/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
import axios, { type AxiosInstance, type InternalAxiosRequestConfig } from 'axios'
import { ElMessage } from 'element-plus'
import { storage } from '@/utils/storage'

let unauthorizedHandler: (() => void) | undefined
let licenseDeniedHandler: (() => void) | undefined

/** 注册未授权后的导航行为，避免请求层绑定某个发布渠道的路由表。 */
export function setUnauthorizedHandler(handler: () => void) {
  unauthorizedHandler = handler
}

/**
 * 注册"功能授权被拒"后的行为：服务端明确返回授权拒绝时刷新授权相关导航。
 * 普通权限 403 不触发，避免把角色不足误判成未购买。
 */
export function setLicenseDeniedHandler(handler: (() => void) | undefined) {
  licenseDeniedHandler = handler
}

/** 授权拒绝在响应 data 中的原因标识，与后端 LicenseDenial 保持一致。 */
const LICENSE_DENIAL_REASON = 'LICENSE_FEATURE_REQUIRED'

function isLicenseDenial(payload: unknown): boolean {
  if (!payload || typeof payload !== 'object') return false
  const data = (payload as { data?: unknown }).data
  return Boolean(data && typeof data === 'object'
    && (data as Record<string, unknown>).reason === LICENSE_DENIAL_REASON)
}

/** 可选调用可传 silentError: true —— 失败不弹全局错误提示 (由调用方自行兜底) */
declare module 'axios' {
  export interface AxiosRequestConfig {
    silentError?: boolean
  }
}

const service: AxiosInstance = axios.create({
  baseURL: '/',
  timeout: 60000
})

service.interceptors.request.use((config: InternalAxiosRequestConfig) => {
  const token = storage.getToken()
  if (token) config.headers.Authorization = `Bearer ${token}`
  return config
})

service.interceptors.response.use(
  (resp) => {
    const data = resp.data
    // Blob 响应（DOWN/预览/PDF 下载）：包装为 { data: Blob }，保持组件统一用 resp.data 拿 Blob
    if (data instanceof Blob) return { data }
    if (data && typeof data === 'object' && 'code' in data) {
      if (data.code === 0) return data
      if (!resp.config?.silentError) ElMessage.error(data.message || '请求失败')
      // 把完整的 data 带上 details 传给调用方
      return Promise.reject(data)
    }
    return data
  },
  async (err) => {
    const status = err.response?.status
    let msg = err.response?.data?.message || err.message
    // 当请求声明 responseType: 'blob' 时，后端返回的业务错误仍是 JSON，
    // 但会被 Axios 包成 Blob；这里解出 message，避免只能看到 "Request failed with status code 400"。
    const payload = err.response?.data
    if (payload && typeof Blob !== 'undefined' && payload instanceof Blob) {
      try {
        const text = await payload.text()
        const parsed = JSON.parse(text)
        if (parsed && typeof parsed.message === 'string' && parsed.message) {
          msg = parsed.message
        }
      } catch {
        // 非 JSON 错误体（如网关 HTML）保留原始错误信息
      }
    }
    if (err.code === 'ECONNABORTED' && msg.includes('timeout')) {
      msg = '查询超时，请尝试减少数据量或简化查询条件'
    }
    err.bizMessage = msg
    // 授权拒绝：标记原因并刷新导航；普通权限 403 不改变导航状态。
    err.licenseDenied = isLicenseDenial(err.response?.data)
    if (err.licenseDenied) licenseDeniedHandler?.()
    if (status === 401) {
      storage.removeToken()
      storage.removeUser()
      unauthorizedHandler?.()
    }
    if (!err.config?.silentError) ElMessage.error(msg || '网络异常')
    return Promise.reject(err)
  }
)

export default service
