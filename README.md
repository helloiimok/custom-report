# CustomReport 动态报表平台 · 社区版

[![License: AGPL v3](https://img.shields.io/badge/License-AGPL%20v3-blue.svg)](./LICENSE)
![Java 21](https://img.shields.io/badge/Java-21-orange)
![Spring Boot 3.5](https://img.shields.io/badge/Spring%20Boot-3.5-brightgreen)
![Vue 3](https://img.shields.io/badge/Vue-3-42b883)

**不迁移数据、不改业务表，把数据库里已有的一张表，做成能查、能看板的报表系统。**

> 本仓库是 **CustomReport 社区版（AGPL-3.0）源码**。
> 数据采集与审批写回、数据大屏、打印套打、调度 / 订阅 / 预警、Open API / 嵌入集成、
> 字段级脱敏、血缘与影响分析、发布中心、企业身份联邦（OIDC/SCIM）、多租户平台运营、
> AI 助手（AI 问数，AI 生成报表 / 大屏 / 看板 / 打印版式）等增强能力在**完整版**中提供，
> **不在本仓库**；完整版为商业授权。

**快速导航**：[快速开始](#快速开始docker) · [它能做什么](#它能做什么社区版) · [社区版与完整版](#社区版与完整版) · [从源码构建](#从源码构建) · [授权模式](#授权模式先看这里) · [参与贡献](#参与贡献) · [安全策略](./SECURITY.md)

---

## 它能做什么（社区版）

| 能力 | 一句话 |
|---|---|
| **报表** | 参数化 SQL + 字典翻译 + 多级表头 + 条件格式，导出 Excel / PDF |
| **数据看板** | 指标卡与柱 / 条 / 折线 / 面积 / 饼 / 散点等图表，筛选器联动 |
| **数据集与指标** | SQL 模板 + 参数，复用于报表与看板；可把数据集当虚拟表参与 JOIN |
| **动态字典** | SQL / 手动双模式，树形、级联、远程搜索、懒加载 |
| **合订报表** | 多个报表合并参数、整册执行与导出 |
| **导出** | 同步导出 + 异步导出任务，大数据量不阻塞 |
| **可视化 SQL 构造器** | 拖拽表和字段自动生成 SQL，执行前可预览，参数化绑定、禁止拼接 |
| **列字典** | 查询结果按列做 value→label 翻译，导出同样翻译 |
| **权限与治理** | 用户 / 角色 / 部门、报表分类权限、行级数据权限、审计日志、执行历史、查询缓存、站内消息 |

### 可视化 SQL 构造器

拖拽表和字段自动生成 SQL，执行前可预览，参数化绑定，禁止拼接。

![可视化 SQL 构造器](docs/readme-images/sql-builder.jpg)

---

## 社区版与完整版

| 能力 | 社区版（本仓库） | 完整版 |
|---|---|---|
| 报表 / 数据集 / 指标 / 看板 / 图表 / 字典 / 合订 / 导出 / 权限 / 审计 | ✅ | ✅ |
| 数据采集（已有表 → 表单 → 校验 → 审批 → 写回原表） | — | ✅ |
| 数据大屏（地图下钻、单块放大、轮播） | — | ✅ |
| 打印套打（xlsx 模板、分组分页、整册 PDF） | — | ✅ |
| 调度任务 / 订阅 / 预警（站内信 · 邮件 · Webhook） | — | ✅ |
| Open API / 嵌入令牌 / 发布中心 | — | ✅ |
| 字段级脱敏 / 血缘与影响分析 | — | ✅ |
| 企业身份联邦（OIDC + SCIM）/ 多租户平台运营 | — | ✅ |
| AI 助手（AI 问数，AI 生成报表 / 大屏 / 看板 / 打印版式） | — | ✅ |

社区版构建边界以 [`release/community-release.yml`](./release/community-release.yml) 为准（编译期裁剪）；
完整版增强能力由部署授权文件按功能控制。

---

## 快速开始（Docker）

```bash
git clone https://github.com/helloiimok/custom-report.git
cd custom-report
cp .env.example .env      # 填入 DB_PASSWORD / JWT_SECRET / CRYPTO_SECRET / EMBED_SIGN_SECRET

# 1) 构建前端（社区版入口）
cd frontend && npm ci && npm run build:community && cd ..

# 2) 起数据库 + 后端 + nginx（首次会构建后端镜像）
docker compose up -d --build
```

打开 http://localhost 。首次启动用历史引导账号登录后需强制修改密码。

> 内网 / 本机 HTTP 演示：在 `.env` 里加 `NGINX_ENABLE_HTTPS=false`（默认走 HTTPS，80 会 308 跳 443）。
> 用域名 + HTTPS：把证书放到 `nginx/ssl/fullchain.pem` 与 `nginx/ssl/privkey.pem`，并设置 `SERVER_NAME=your.domain`。

本地开发（社区渠道）：

```bash
# 数据库
docker run -d --name custom-report-db -p 5432:5432 \
  -e POSTGRES_DB=custom_report -e POSTGRES_USER=postgres -e POSTGRES_PASSWORD=postgres \
  postgres:16-alpine

# 后端（18089）
cd backend && mvn -Pcommunity spring-boot:run

# 前端（3008，打开 http://localhost:3008/index-community.html）
cd frontend && npm install && npx vite --mode community
```

---

## 从源码构建

**后端（社区渠道）**

```bash
cd backend
mvn -Pcommunity -DskipTests package        # 产物：backend/target/custom-report-backend-*.jar
```

**前端（社区渠道）**

```bash
cd frontend
npm ci
npm run build:community                     # 产物：frontend/dist/
```

**镜像**

```bash
docker build -f backend/Dockerfile.community -t custom-report-community:local .
```

环境变量见 [`.env.example`](./.env.example)（必填：`DB_PASSWORD` / `JWT_SECRET` / `CRYPTO_SECRET` / `EMBED_SIGN_SECRET`）。

---

## 它适合什么，不适合什么

**适合**：经营/运营报表、参数化查询、周期性数据汇总、给管理层看的看板、需要留痕与权限控制的查询场景。

**不适合**：高并发的核心交易系统。它是辅助工具，不是主力生产系统。

复杂业务逻辑仍然要写 SQL。

**数据源**：PostgreSQL / MySQL / Oracle（Oracle JDBC 驱动不随本项目分发，见下）。

---

## 授权模式（先看这里）

本项目以 **AGPL-3.0** 开源发布，完整条款见 [LICENSE](./LICENSE)。你可以在履行 AGPL-3.0 义务的前提下使用、修改和传播本项目；通过网络向用户提供本软件或修改版本时，请按第 13 条向这些用户提供对应源码。

个人学习、评估和内部使用可以先直接体验项目，并按照 AGPL-3.0 履行适用义务。对于具体场景是否满足许可要求，建议结合实际部署和传播方式进行判断，必要时寻求专业意见。

### 使用提示

本项目是技术产品，按“现状”提供，用于帮助使用者完成报表配置、数据处理和系统集成。使用者应自行评估本项目是否适合其业务场景，并自行负责部署配置、权限控制、数据备份、信息安全、业务结果核验及相关法律合规。项目维护者不保证软件持续可用、完全无缺陷或适合特定用途。因使用、配置、修改、集成、部署或依赖本项目产生的业务中断、数据损失、数据错误、合规问题或其他损失，原则上由使用者自行承担；但适用法律明确不得排除或限制的责任除外。

- 第三方组件许可：[THIRD-PARTY-LICENSES.md](./THIRD-PARTY-LICENSES.md)
- 贡献代码前请先读：[CONTRIBUTING.md](./CONTRIBUTING.md)（需要签 CLA）

> ⚠️ Oracle JDBC 驱动**不随本项目分发**，请放在 `backend/lib/` 并自行从 Oracle 获取，
> 详见 [backend/lib/README.md](./backend/lib/README.md)。

---

## 技术栈

**后端**
- Java 21 + Spring Boot 3.5
- MyBatis-Plus + Druid
- Flyway 自动迁移
- Spring Security + JWT
- 国密 SM4（Bouncy Castle）— 数据源密码加密存储
- FastExcel + openpdf — Excel / PDF 导出
- PostgreSQL 16

**前端**
- Vue 3 + TypeScript + Vite 5
- Element Plus + Pinia + vue-router

---

## 项目结构

```
custom-report/
├── backend/                                       # Spring Boot 3 后端
│   ├── src/main/java/com/customreport/
│   │   ├── common/                                # R 响应、BizException、PageResult、SM4 CryptoUtil
│   │   ├── config/                                # SecurityConfig（路由白名单）
│   │   ├── security/                              # JwtUtil, JwtAuthFilter, LoginUser
│   │   ├── infra/                                 # 审计、动态数据源、SQL 执行器（Druid 白名单）
│   │   └── module/
│   │       ├── auth/ user/ permission/ security/  # 登录、用户/角色/部门、权限
│   │       ├── audit/ license/                    # 审计、部署授权
│   │       ├── datasource/ dataset/ report/       # 数据源、数据集与指标、报表定义与执行
│   │       ├── composite/ dashboard/ chart/       # 合订报表、看板、图表
│   │       ├── dict/ dynamicdict/ columndict/     # 字典、动态字典、列字典
│   │       ├── category/ cellstyle/ headerconfig/ # 分类树、单元格样式、多级表头
│   │       ├── exporttask/ executionlog/ cache/   # 导出任务、执行历史、查询缓存
│   │       ├── message/ favorite/ menu/           # 站内消息、收藏、菜单
│   │       └── community/                         # 社区渠道适配
│   ├── src/community/resources/                   # 社区渠道配置与独立迁移基线
│   └── src/test/                                  # 单元 / 集成测试
├── frontend/                                      # Vue 3 + Element Plus（社区入口 index-community.html）
├── nginx/                                         # Nginx 反向代理配置
├── release/community-release.yml                  # 社区版渠道清单（构建边界）
├── docker-compose.yml                             # 一键部署编排
└── README.md
```

---

## 参与贡献

欢迎提交 Issue、改进文档、补充测试或贡献代码：

- 提交 Issue 前请先搜索是否已有相同问题；缺陷与功能建议请使用 Issue 模板。
- 提交代码前请阅读 [CONTRIBUTING.md](./CONTRIBUTING.md)。外部贡献需要签署 CLA。
- 分支命名建议 `feature/xxx`、`fix/xxx`、`docs/xxx`，PR 请说明改动范围与验证方式。
- 发现安全漏洞请不要公开提交，按 [SECURITY.md](./SECURITY.md) 私密报告。
- 参与本项目即表示同意遵守 [CODE_OF_CONDUCT.md](./CODE_OF_CONDUCT.md)。

## 路线图

- 社区版：报表执行与导出体验、看板与图表、动态字典、查询缓存与性能。
- 路线图会随 Issue 反馈调整；见 GitHub Issues 的 `good first issue` / `help wanted`。
