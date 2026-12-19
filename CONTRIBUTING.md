# 贡献指南

感谢你愿意为 CustomReport 做贡献。在提交代码之前，请先读完这一页。

## 为什么贡献前要签 CLA

CustomReport 以 AGPL-3.0 开源发布。为了保留未来采用不同授权安排的空间，我们需要
拥有足够完整的版权，因此外部贡献需要先签署
贡献者许可协议（CLA；协议文本可向项目维护者索取）。

签署 CLA 不会影响你继续按自己的方式使用和分发自己的贡献；它使项目维护者拥有以
其他许可条款再授权该贡献的权利，以便在需要时统一管理项目的授权。

## 贡献流程

1. **先开 Issue 讨论**。新功能、重构、依赖升级都请先描述清楚场景和方案，
   避免你写完几百行之后发现方向不一致。
2. **签署 CLA**。在 Issue 或 PR 中回复一句：
   > 我已阅读并同意《贡献者许可协议》，同意按其中条款授权本次贡献。

   并在 PR 描述里附上你的姓名与邮箱，便于归档。
3. **Fork 并开发**。分支命名建议 `feature/xxx`、`fix/xxx`。
4. **提交 PR**，描述里写清楚：改动内容、影响范围、验证方式。

## 代码要求

- **语言**：代码注释、提交信息、Issue、PR 描述统一用中文；标识符、文件路径、
  API 路径保留英文。
- **版权头**：新增源文件请带上 SPDX 头（见下）。
- **测试**：修 Bug 请附上能复现的测试或复现步骤；新功能请补单元测试。
  后端 `mvn test`，前端 `npm run test:unit` 需通过。
- **不要提交**：
  - 任何真实客户的数据库连接信息、账号密码；
  - Oracle JDBC 驱动等**不可再分发**的第三方 jar；
  - `node_modules/`、`target/`、构建产物；
  - 与本项目无关的大段格式化改动（会让 review 无从下手）。

## 新增源文件的版权头

Java：

```java
/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
```

Vue / TypeScript：

```ts
/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
```

新增源文件请按上述格式补齐版权头。

## 提交信息

沿用现有的 Conventional Commits 风格：

```
feat: 打印模板支持页码变量
fix: 修复 Blob 响应被拦截器误判导致下载失败
docs: 补充数据源加密说明
```

## 关于第三方代码

不要引入与本项目许可不兼容的代码。提交前请确认：

- 复制来的代码有明确的、允许再分发的许可；
- 新增依赖的许可不是 GPL / AGPL / SSPL / BUSL 这类会带来传染或商用限制的条款
  （若确有必要，请先在 Issue 中说明理由）；
- 不粘贴来源不明或没有授权声明的代码片段。
