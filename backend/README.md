# custom-report-backend

Spring Boot 3 + Java 21 + MyBatis-Plus 3.5.5 + Druid 1.2.23 + PostgreSQL 18 + 国密 SM4

## 启动

### 1. 准备 PostgreSQL
```bash
psql -U postgres
CREATE DATABASE custom_report;
\q
```

### 2. 配置（可选）
数据库连接口令必须通过 `DB_PASSWORD` 注入，库名 `custom_report`。
如需修改，编辑 `src/main/resources/application-dev.yml`。

### 3. 必需环境变量
```bash
export JWT_SECRET="<使用密码管理器生成的高熵随机值>"       # 32+ 字节
export CRYPTO_SECRET="<使用密码管理器生成的高熵随机值>"   # 16+ 字节
export EMBED_SIGN_SECRET="<使用密码管理器生成的高熵随机值>"
export DB_PASSWORD="<由部署环境注入>"
```

### 4. 可选环境变量 (M5 调度邮件)
```bash
export MAIL_HOST=smtp.example.com
export MAIL_PORT=465
export MAIL_USERNAME=alerts@example.com
export MAIL_PASSWORD=xxxx
export MAIL_AUTH=true
export MAIL_STARTTLS=true
export MAIL_FROM=alerts@example.com
```

### 5. 启动
```bash
export SPRING_PROFILES_ACTIVE=dev
mvn -DskipTests spring-boot:run
```

主配置默认使用 `prod`。本地开发必须显式设置 `SPRING_PROFILES_ACTIVE=dev`；
未显式设置时按生产约束运行。开发许可豁免仅对本机请求生效，远程访问仍会拒绝商业功能。

首次启动 Flyway 会自动：
- V1 创建所有元数据表 (用户/角色/部门/数据源/分类/报表/参数)
- V2 插入 admin 账号 + 3 个基础角色
- V3 合订报表 datasource_id 可空
- V4 调度任务 + 调度日志

## 默认账号

| 用户名 | 密码 | 角色 |
|---|---|---|
| 一次性引导账号 | 按部署流程获取，首次登录改密 | SUPER_ADMIN |

> ⚠️ 首次登录后必须改密

## 端口

后端: **18089** (可改 `application.yml`)

## 模块结构

```
src/main/java/com/customreport/
├── common/                  # R 响应, BizException, PageResult, SM4 CryptoUtil
├── config/                  # SecurityConfig (路由白名单)
├── security/                # JwtUtil, JwtAuthFilter (pv 校验), LoginUser, UserDetailsService
├── infra/
│   ├── audit/               # 异步审计服务 (@Async)
│   ├── datasource/          # 动态数据源 (Druid + 连接池缓存)
│   └── exec/                # SQL 执行器 (Druid Parser 白名单)
└── module/
    ├── auth/                # 登录 + AuthService + SSO 预留
    ├── user/                # 用户/角色/部门
    ├── datasource/          # 数据源 CRUD
    ├── category/            # 分类树 (M6 拖拽 + 防环)
    ├── report/              # 报表定义 + 执行 + 慢查询监控
    ├── composite/           # 合订报表 (M4 定义, M9 内联执行 + 图表, M13 跨子报表对比)
    ├── embed/               # 嵌入令牌 (M4)
    ├── integration/         # 集成应用 + Open API (M3)
    ├── audit/               # 审计日志查询 (M3 + M4)
    ├── dict/                # 字典管理 (M4)
    ├── dynamicdict/         # 动态字典 (M8)
    ├── schedule/            # 调度任务 + 邮件 (M5)
    ├── executionlog/        # 执行历史 + 慢查询筛选 (M7-C)
    ├── exporttask/          # 异步导出任务 (M7-C)
    ├── permission/          # 分类权限 + 权限版本服务 (M7-D + M9)
    ├── favorite/            # 报表收藏 (M9)
    ├── chart/               # 图表可视化配置 (M9)
    ├── headerconfig/        # 表头配置入库 (M9)
    ├── message/             # 站内消息 (M7-B)
    ├── subscription/        # 报表订阅推送 (M10)
    ├── alert/               # 数据预警告警 (M11)
    └── version/             # 报表版本管理 (M12)
```

## Flyway 迁移

按顺序 (当前 V30):
- V1__init_schema.sql - 8 张核心表
- V2__seed_admin.sql - admin + 角色
- V3__composite_datasource_nullable.sql - 合订报表允许无数据源
- V4__report_schedule.sql - 调度任务表
- V5~V18 - 脱敏/告警/分类权限/执行日志/导出/血缘/动态字典/表头配置等
- V19__report_header_config.sql - 表头配置入库
- V20__user_permission_version.sql - 权限版本号 (M9)
- V21__user_favorite_report.sql - 报表收藏 (M9)
- V22__report_chart_config.sql - 图表配置 (M9)
- V23__chart_aggregation.sql - 图表聚合方式 (M9)
- V24__dynamic_dict_label_api_url.sql - 动态字典 label_api_url 字段 (M9)
- V25__role_report_created_at.sql - sys_role_report 增加 created_at (M7-D 报表级授权)
- V26__report_subscription.sql - 报表订阅推送 (M10)
- V27__report_alert_rule.sql - 数据预警告警规则 (M11)
- V28__alert_rule_nullable.sql - rule_config 允许 NULL
- V29__report_version.sql - 报表版本管理 (M12)
- V30__version_snapshot_nullable.sql - snapshot 允许 NULL

修改: 加 V31__xxx.sql, 永远不要改历史 V 文件。

## 安全设计

- **JWT**: 8 小时过期, Bearer Token, 含 `pv` 权限版本号 (变更即时失效)
- **SM4/CBC/PKCS7Padding**: 数据源密码、集成应用密钥
- **SQL 白名单**: 只允许 `SQLSelectStatement`, 拒绝 DML/DDL
- **参数化绑定**: `#{name}` → `?` + NamedParameterJdbcTemplate 防注入
- **审计**: `@EnableAsync` 异步写 `audit_log.request_payload` JSONB
- **Open API 独立鉴权**: `roles=["APP"]` + IP 白名单 + `allowed_reports` 双重管控
- **嵌入令牌**: 24 字符 URL-safe 随机串 + 过期 + 可吊销

## 常用命令

```bash
mvn -DskipTests compile         # 仅编译
mvn -DskipTests spring-boot:run # 启动
mvn clean package               # 打 jar
mvn test                        # 跑测试 (115 个单元测试)
```

## 健康检查

`GET http://localhost:18089/actuator/health` (Actuator 已引入, 公开端点)
