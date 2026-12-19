# custom-report-frontend

Vue 3.4 + TypeScript 5.4 + Vite 5 + Element Plus 2.14 + Pinia

## 启动

```bash
npm install
npm run dev
```

默认 `http://localhost:3008`，通过 Vite proxy 转发 `/api` 到 `http://localhost:18089`。

首次启动的引导账号会强制修改密码；请按部署环境的安全流程获取一次性引导凭据。

## 常用命令

```bash
npm run dev          # 启动开发服务
npm run build        # 生产构建 (vue-tsc + vite build)
npm run preview      # 预览生产构建
```

## 目录结构

```
src/
├── api/                     # 各模块接口封装 (auth, report, schedule, ...)
├── views/                   # 页面
│   ├── Login.vue
│   ├── Layout.vue           # 含侧边栏菜单
│   ├── Home.vue             # 仪表盘 (M6)
│   ├── Datasource.vue
│   ├── Category.vue         # 多级树 (M6 拖拽)
│   ├── Report.vue
│   ├── ReportExecute.vue
│   ├── EmbedToken.vue       # 管理
│   ├── EmbedView.vue        # 公开嵌入页
│   ├── IntegrationApp.vue
│   ├── AuditLog.vue
│   ├── Dict.vue
│   └── Schedule.vue         # 调度任务 (M5)
├── router/
│   └── index.ts             # 路由 + 公开路由守卫
├── stores/
│   └── auth.ts              # Pinia (登录/登出/获取用户)
├── utils/
│   ├── request.ts           # axios 实例 + 拦截器
│   └── storage.ts           # localStorage 封装
├── App.vue
├── main.ts
└── env.d.ts
```

## API 调用约定

后端统一响应信封 `{code, data, message}`, 拦截器对 `code===0` 返回整个信封。  
调用方访问 `resp.data.actualField` 拿真实数据。

```ts
const resp: any = await reportApi.page({ pageNum: 1, pageSize: 20 })
const records = resp.data.records
const total = resp.data.total
```

## 路由守卫

`router/index.ts` 的 `beforeEach`:
- 公开路由 (meta.public = true): login, embed/:token 放行
- 其他路由: 无 token 跳 /login

公开路由白名单: `/login`, `/embed/:token`, `/api/auth/login` 等后端白名单
