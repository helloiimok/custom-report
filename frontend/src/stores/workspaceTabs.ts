/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
import { defineStore } from 'pinia'
import type { RouteLocationNormalizedLoaded } from 'vue-router'
import { storage } from '@/utils/storage'

export interface WorkspaceTab {
  key: string
  fullPath: string
  path: string
  title: string
  closable: boolean
}

interface WorkspaceTabsState {
  tabs: WorkspaceTab[]
  activeKey: string
}

const HOME_TAB: WorkspaceTab = {
  key: '/home',
  fullPath: '/home',
  path: '/home',
  title: '首页',
  closable: false
}

const MAX_TABS = 20

function sanitizeState(raw: WorkspaceTabsState | null): WorkspaceTabsState {
  const rawTabs = Array.isArray(raw?.tabs) ? raw!.tabs : []
  const tabs = rawTabs.filter((tab) => tab && typeof tab.key === 'string' && typeof tab.fullPath === 'string' && typeof tab.path === 'string')
  const mergedTabs = tabs.some((tab) => tab.key === HOME_TAB.key)
    ? tabs.map((tab) => tab.key === HOME_TAB.key ? { ...tab, closable: false, title: tab.title || HOME_TAB.title } : tab)
    : [HOME_TAB, ...tabs]
  const activeKey = raw?.activeKey && mergedTabs.some((tab) => tab.key === raw.activeKey)
    ? raw.activeKey
    : mergedTabs[0].key
  return { tabs: mergedTabs, activeKey }
}

export const useWorkspaceTabsStore = defineStore('workspaceTabs', {
  state: (): WorkspaceTabsState => sanitizeState(storage.getWorkspaceTabsState<WorkspaceTabsState>()),
  actions: {
    persist() {
      storage.setWorkspaceTabsState({ tabs: this.tabs, activeKey: this.activeKey })
    },
    trackRoute(route: Pick<RouteLocationNormalizedLoaded, 'meta' | 'path' | 'fullPath' | 'name'>) {
      if (route.meta?.public) return
      const fullPath = route.fullPath || route.path
      const title = (typeof route.meta?.title === 'string' && route.meta.title)
        ? route.meta.title
        : (typeof route.name === 'string' ? route.name : route.path)
      const tab: WorkspaceTab = {
        key: fullPath,
        fullPath,
        path: route.path,
        title,
        closable: route.path !== HOME_TAB.path
      }

      const existsIndex = this.tabs.findIndex((item) => item.key === tab.key)
      if (existsIndex >= 0) {
        this.tabs[existsIndex] = { ...this.tabs[existsIndex], ...tab }
      } else {
        this.tabs.push(tab)
        if (this.tabs.length > MAX_TABS) {
          const removeIndex = this.tabs.findIndex((item) => item.closable && item.key !== tab.key)
          if (removeIndex >= 0) this.tabs.splice(removeIndex, 1)
        }
      }

      this.activeKey = tab.key
      this.persist()
    },
    setActive(key: string) {
      if (!this.tabs.some((item) => item.key === key)) return
      this.activeKey = key
      this.persist()
    },
    removeTab(key: string) {
      const index = this.tabs.findIndex((item) => item.key === key)
      if (index < 0) return this.activeKey
      if (!this.tabs[index].closable) return this.activeKey

      const isActive = this.activeKey === key
      this.tabs.splice(index, 1)

      if (!this.tabs.length) this.tabs = [HOME_TAB]
      if (isActive) {
        const next = this.tabs[index] || this.tabs[index - 1] || this.tabs[0]
        this.activeKey = next.key
      }

      this.persist()
      return this.activeKey
    },
    // 关闭指定 tab 左侧所有可关闭 tab（首页固定不可关闭）。
    // 返回被关闭的 key 列表，供上层失效 keep-alive 缓存。
    closeLeftOf(key: string): string[] {
      const index = this.tabs.findIndex((item) => item.key === key)
      if (index <= 0) return []
      const closed = this.tabs.slice(0, index).filter((item) => item.closable).map((item) => item.key)
      if (!closed.length) return closed

      const closedSet = new Set(closed)
      this.tabs = this.tabs.filter((item) => !closedSet.has(item.key))
      if (closedSet.has(this.activeKey)) this.activeKey = key

      this.persist()
      return closed
    },
    // 关闭指定 tab 右侧所有可关闭 tab。返回被关闭的 key 列表。
    closeRightOf(key: string): string[] {
      const index = this.tabs.findIndex((item) => item.key === key)
      if (index < 0 || index === this.tabs.length - 1) return []
      const closed = this.tabs.slice(index + 1).filter((item) => item.closable).map((item) => item.key)
      if (!closed.length) return closed

      const closedSet = new Set(closed)
      this.tabs = this.tabs.filter((item) => !closedSet.has(item.key))
      if (closedSet.has(this.activeKey)) this.activeKey = key

      this.persist()
      return closed
    },
    // 关闭所有可关闭 tab（保留固定的首页）。返回被关闭的 key 列表。
    closeAll(): string[] {
      const closed = this.tabs.filter((item) => item.closable).map((item) => item.key)
      if (!closed.length) return closed

      this.tabs = this.tabs.filter((item) => !item.closable)
      if (!this.tabs.length) this.tabs = [HOME_TAB]
      this.activeKey = HOME_TAB.key

      this.persist()
      return closed
    },
    reset() {
      this.tabs = [HOME_TAB]
      this.activeKey = HOME_TAB.key
      this.persist()
    }
  }
})

