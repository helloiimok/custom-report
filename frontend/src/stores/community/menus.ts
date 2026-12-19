/* 社区版菜单存储：只保留正式社区菜单，不加载增强菜单和动态采集入口。 */
import { defineStore } from 'pinia'
import { menuApi, type MenuNode } from '@/api/menu'
import { storage } from '@/utils/storage'

const COMMUNITY_MENU_PATHS = new Set([
  '/home', '/my-reports', '/dashboards', '/datasets', '/metrics', '/sql-builder',
  '/datasources', '/categories', '/reports', '/audit-logs', '/dicts',
  '/export-tasks', '/execution-logs', '/dynamic-dicts', '/messages',
  '/cache-admin', '/admin/menus', '/admin/access'
])

const fallbackDirs: Array<[string, string, string, string, string]> = [
  ['grp-workspace', '工作台', 'Odometer', 'COMMON', ''],
  ['grp-report', '报表开发', 'DataAnalysis', 'ADMIN', 'SUPER_ADMIN'],
  ['grp-ops', '运维监控', 'Monitor', 'ADMIN', 'SUPER_ADMIN'],
  ['grp-system', '系统设置', 'Setting', 'ADMIN', 'SUPER_ADMIN']
]

const fallbackRows: Array<[string, string, string, string, string, string, string, string]> = [
  ['home', '首页', '/home', 'HomeFilled', 'COMMON', '', '', ''],
  ['my-reports', '我的报表', '/my-reports', 'Menu', 'COMMON', '', '', 'grp-workspace'],
  ['dashboards', '数据看板', '/dashboards', 'DataBoard', 'COMMON', '', '', 'grp-workspace'],
  ['messages', '站内消息', '/messages', 'Bell', 'COMMON', '', '', 'grp-workspace'],
  ['datasets', '数据集', '/datasets', 'Coin', 'ADMIN', 'SUPER_ADMIN', '', 'grp-report'],
  ['datasources', '数据源', '/datasources', 'Coin', 'ADMIN', 'SUPER_ADMIN', '', 'grp-report'],
  ['reports', '报表定义', '/reports', 'Document', 'ADMIN', 'SUPER_ADMIN', '', 'grp-report'],
  ['categories', '报表分类', '/categories', 'Folder', 'ADMIN', 'SUPER_ADMIN', '', 'grp-report'],
  ['metrics', '指标中心', '/metrics', 'Histogram', 'ADMIN', 'SUPER_ADMIN', '', 'grp-report'],
  ['sql-builder', 'SQL 构造器', '/sql-builder', 'Edit', 'ADMIN', 'SUPER_ADMIN', '', 'grp-report'],
  ['execution-logs', '执行历史', '/execution-logs', 'Histogram', 'ADMIN', 'SUPER_ADMIN', '', 'grp-ops'],
  ['export-tasks', '导出任务', '/export-tasks', 'Download', 'ADMIN', 'SUPER_ADMIN', '', 'grp-ops'],
  ['cache-admin', '查询缓存', '/cache-admin', 'Collection', 'ADMIN', 'SUPER_ADMIN', '', 'grp-ops'],
  ['audit-logs', '审计日志', '/audit-logs', 'Tickets', 'ADMIN', 'SUPER_ADMIN', '', 'grp-ops'],
  ['admin-access', '用户与权限', '/admin/access', 'User', 'ADMIN', 'SUPER_ADMIN', '', 'grp-system'],
  ['dicts', '字典管理', '/dicts', 'Collection', 'ADMIN', 'SUPER_ADMIN', '', 'grp-system'],
  ['dynamic-dicts', '参数定义', '/dynamic-dicts', 'Files', 'ADMIN', 'SUPER_ADMIN', '', 'grp-system'],
  ['admin-menus', '菜单管理', '/admin/menus', 'Operation', 'ADMIN', 'SUPER_ADMIN', '', 'grp-system']
]

function unwrap<T>(response: any): T {
  return (response?.data ?? response) as T
}

function fallbackMenus(): MenuNode[] {
  const user = storage.getUser<{ roles?: string[]; tenantCode?: string }>()
  const roles = user?.roles || []
  const tenantCode = user?.tenantCode || ''
  const tenantMode = storage.getLoginOptions<{ tenantMode?: string }>()?.tenantMode
  const roleAllowed = (requiredRoles: string) =>
    !requiredRoles || requiredRoles.split(',').some(role => roles.includes(role))
  const platformAllowed = (code: string) => code !== 'admin-menus'
    || (tenantCode === 'default' && roles.includes('SUPER_ADMIN'))
  const make = (id: number, parentId: number | null, code: string, title: string, path: string | null,
                icon: string, category: string, requiredRoles: string, featureKey: string,
                sortOrder: number, menuType: 'MENU' | 'DIR'): MenuNode => {
    const allowedByRole = roleAllowed(requiredRoles)
    const allowedByPlatform = platformAllowed(code)
    return {
      id, parentId, code, title, path, icon, category: category as MenuNode['category'],
      menuType, featureKey: featureKey || null, requiredRoles,
      platformOnly: code === 'admin-menus', sortOrder,
      enabled: true, builtin: true, lockedBehavior: 'HIDE', remark: '',
      accessible: allowedByRole && allowedByPlatform, visible: allowedByRole && allowedByPlatform,
      locked: false, children: []
    }
  }
  const dirIds = new Map<string, number>()
  const dirs = fallbackDirs.map(([code, title, icon, category, requiredRoles], index) => {
    const id = -(index + 1)
    dirIds.set(code, id)
    return make(id, null, code, title, null, icon, category, requiredRoles, '', (index + 1) * 10, 'DIR')
  })
  const pages = fallbackRows.map(([code, title, path, icon, category, requiredRoles, featureKey, parentCode], index) =>
    make(-(100 + index), dirIds.get(parentCode) ?? null, code, title, path, icon, category,
      requiredRoles, featureKey, (index + 1) * 10, 'MENU'))
  const all = [...dirs, ...pages]
  const byId = new Map(all.map(node => [node.id, node]))
  const roots: MenuNode[] = []
  for (const node of all) {
    const parent = node.parentId == null ? null : byId.get(node.parentId)
    if (parent) parent.children.push(node)
    else roots.push(node)
  }
  for (const dir of dirs) if (!dir.children.some(child => child.visible)) dir.visible = false
  return roots
}

function filterCommunityMenus(items: MenuNode[]): MenuNode[] {
  return items
    .map(item => ({ ...item, children: filterCommunityMenus(item.children || []) }))
    .filter(item => item.menuType === 'DIR' || (item.path !== null && COMMUNITY_MENU_PATHS.has(item.path)))
    .filter(item => item.menuType === 'DIR' ? item.children.length > 0 : true)
}

export const useMenuStore = defineStore('menus', {
  state: () => ({ items: [] as MenuNode[], loadedToken: '', loadingToken: '', loading: null as Promise<void> | null, fallback: false }),
  actions: {
    clear() {
      this.items = []
      this.loadedToken = ''
      this.loadingToken = ''
      this.loading = null
      this.fallback = false
    },
    async load(force = false) {
      const token = storage.getToken() || ''
      if (!token) { this.clear(); return }
      if (!force && this.loadedToken === token) return
      if (!force && this.loading && this.loadingToken === token) return this.loading
      this.loadingToken = token
      this.loading = (async () => {
        try {
          const response = await menuApi.current()
          if (storage.getToken() !== token) return
          const loaded = unwrap<MenuNode[]>(response)
          this.items = filterCommunityMenus(Array.isArray(loaded) ? loaded : fallbackMenus())
          this.fallback = !Array.isArray(loaded)
        } catch {
          if (storage.getToken() !== token) return
          this.items = filterCommunityMenus(fallbackMenus())
          this.fallback = true
        } finally {
          if (storage.getToken() === token) {
            this.loadedToken = token
            this.loadingToken = ''
            this.loading = null
          }
        }
      })()
      return this.loading
    },
    async refresh() { return this.load(true) },
    canAccess(path: string) {
      if (path === '/home') return true
      const nodes = this.items.flatMap(function flatten(node): MenuNode[] {
        return [node, ...node.children.flatMap(flatten)]
      })
      const basePath = path.startsWith('/reports/execute/') ? '/my-reports'
        : path.startsWith('/dashboards/') ? '/dashboards' : path
      return nodes.some(node => node.path === basePath && node.enabled && node.accessible && !node.locked)
    }
  }
})

export { COMMUNITY_MENU_PATHS }
