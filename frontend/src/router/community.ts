/* 社区版路由：只引用正式社区清单中的页面，不注册增强页面和公开嵌入入口。 */
import { createRouter, createWebHistory } from 'vue-router'
import { storage } from '@/utils/storage'
import { useWorkspaceTabsStore } from '@/stores/workspaceTabs'
import { useMenuStore } from '@/stores/community/menus'
import { authorizeNavigation } from './authorization'

const communityRouter = createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/login', name: 'login', component: () => import('@/views/Login.vue'), meta: { public: true } },
    {
      path: '/change-password',
      name: 'change-password',
      component: () => import('@/views/FirstLoginPasswordChange.vue'),
      meta: { title: '首次登录改密', passwordChange: true }
    },
    {
      path: '/',
      component: () => import('@/views/community/Layout.vue'),
      redirect: '/home',
      children: [
        { path: 'home', name: 'home', component: () => import('@/views/Home.vue'), meta: { title: '首页' } },
        { path: 'my-reports', name: 'my-reports', component: () => import('@/views/MyReports.vue'), meta: { title: '我的报表' } },
        { path: 'dashboards', name: 'dashboards', component: () => import('@/views/Dashboard.vue'), meta: { title: '数据看板' } },
        { path: 'dashboards/new', name: 'dashboard-new', component: () => import('@/views/DashboardEdit.vue'), meta: { title: '新建看板' } },
        { path: 'dashboards/edit/:id', name: 'dashboard-edit', component: () => import('@/views/DashboardEdit.vue'), meta: { title: '编辑看板' } },
        { path: 'dashboards/view/:id', name: 'dashboard-view', component: () => import('@/views/DashboardView.vue'), meta: { title: '查看看板' } },
        { path: 'datasets', name: 'datasets', component: () => import('@/views/Dataset.vue'), meta: { title: '数据集', admin: true } },
        { path: 'metrics', name: 'metrics', component: () => import('@/views/Metric.vue'), meta: { title: '指标中心', admin: true } },
        { path: 'sql-builder', name: 'sql-builder', component: () => import('@/views/SqlBuilder.vue'), meta: { title: 'SQL 构造器', admin: true } },
        { path: 'datasources', name: 'datasources', component: () => import('@/views/Datasource.vue'), meta: { title: '数据源', admin: true } },
        { path: 'categories', name: 'categories', component: () => import('@/views/Category.vue'), meta: { title: '报表分类' } },
        { path: 'reports', name: 'reports', component: () => import('@/views/Report.vue'), meta: { title: '报表定义' } },
        { path: 'reports/execute/:id', name: 'report-execute', component: () => import('@/views/ReportExecute.vue'), meta: { title: '执行报表' } },
        { path: 'audit-logs', name: 'audit-logs', component: () => import('@/views/AuditLog.vue'), meta: { title: '审计日志', admin: true } },
        { path: 'dicts', name: 'dicts', component: () => import('@/views/Dict.vue'), meta: { title: '字典管理', admin: true } },
        { path: 'export-tasks', name: 'export-tasks', component: () => import('@/views/ExportTask.vue'), meta: { title: '导出任务', admin: true } },
        { path: 'execution-logs', name: 'execution-logs', component: () => import('@/views/ExecutionLog.vue'), meta: { title: '执行历史', admin: true } },
        { path: 'dynamic-dicts', name: 'dynamic-dicts', component: () => import('@/views/DynamicDict.vue'), meta: { title: '参数定义', admin: true } },
        { path: 'messages', name: 'messages', component: () => import('@/views/Message.vue'), meta: { title: '站内消息' } },
        { path: 'cache-admin', name: 'cache-admin', component: () => import('@/views/CacheAdmin.vue'), meta: { title: '查询缓存', admin: true } },
        { path: 'admin/menus', name: 'admin-menus', component: () => import('@/views/MenuAdmin.vue'), meta: { title: '菜单管理', admin: true, defaultTenant: true } },
        { path: 'admin/access', name: 'admin-access', component: () => import('@/views/AdminAccess.vue'), meta: { title: '用户与权限', admin: true } }
      ]
    }
  ]
})

communityRouter.beforeEach(async (to) => {
  const user = storage.getUser()
  const roles = Array.isArray(user?.roles) ? user.roles : []
  const tenantCode = typeof user?.tenantCode === 'string' ? user.tenantCode : 'default'
  const loginOptions = storage.getLoginOptions<{ tenantMode?: string }>()
  const tenantMode = loginOptions?.tenantMode === 'SINGLE' ? 'SINGLE' : 'PLATFORM'
  const decision = authorizeNavigation(
    to,
    Boolean(storage.getToken()),
    roles,
    tenantCode,
    tenantMode,
    Boolean(user?.mustChangePassword)
  )
  if (decision !== true) return decision
  if (to.meta.public || to.meta.passwordChange) return true
  const menus = useMenuStore()
  await menus.load()
  if (menus.canAccess(to.path)) return true
  return to.path === '/home' ? true : '/home'
})

communityRouter.afterEach((to) => {
  if (to.meta.public) return
  useWorkspaceTabsStore().trackRoute(to)
})

export default communityRouter
