# 第三方组件许可清单

CustomReport 自身按 AGPL-3.0 或商业授权发布，**不改变**下列第三方组件各自的
许可条款。分发本软件（无论开源版还是商业版）时，你都需要一并遵守这些条款。

> ⚠️ 本清单是人工整理的**概览**，用于快速识别风险项，不能替代法律审查。
> 正式发布前请用文末的命令生成一份权威清单并逐项复核。

## 一、必须处理的风险项

### 1. Oracle JDBC 驱动 —— 不可随产品分发

| 组件 | 版本 | 许可 |
|---|---|---|
| `com.oracle.database.jdbc:ojdbc8` | 19.23.0.0 | Oracle 专有许可（OTN / Free Use Terms） |
| `com.oracle.database.nls:orai18n` | 23.5.0.24.07 | Oracle 专有许可 |

Oracle 的驱动许可**不允许**像开源库那样随意随产品分发。当前 `backend/pom.xml`
把这两个依赖放在 `oracle-driver-local` profile 中，只有在 `backend/lib/` 下
存在本地驱动时才自动启用；CI 和普通开源构建不会解析这两个私有依赖。

`spring-boot-maven-plugin` 默认配置为 `<includeSystemScope>false</includeSystemScope>`，
因此常规发布包不包含 Oracle 驱动。只有本地调试或已获 Oracle 授权的内部环境
才使用 `-Pwith-oracle-driver` 构建包含驱动的私有包，该产物不得对外分发。

客户拿到部署包后，应自行从 Oracle 官方下载驱动并放入 `backend/lib/`，再在
客户自己的环境中构建和运行。无论采用哪种方式，都必须在部署文档里写清楚：
**Oracle 驱动由使用方自行获取并遵守 Oracle 的许可条款**。其他数据源
（PostgreSQL / MySQL）不受影响。

### 2. openpdf（librepdf）

| 组件 | 版本 | 许可 |
|---|---|---|
| `com.github.librepdf:openpdf` | 1.4.2 | MPL-2.0 或 LGPL-2.1（双许可，使用者可选） |

作为**未修改的库**以独立 jar 形式使用，通常不影响你对自己代码的授权选择。
但如果你修改了 openpdf 源码再分发，MPL-2.0 要求公开被修改文件。
**建议不要修改 openpdf 源码**，需要定制就自行封装。

### 3. Flyway

| 组件 | 版本 | 许可 |
|---|---|---|
| `org.flywaydb:flyway-core` | 9.22.x | Apache-2.0（Community 版） |

Community 版可自由使用。注意不要误用 Flyway Teams / Enterprise 的构件，
那些是商业许可。

## 二、常规开源依赖（可放心使用）

### 后端

| 组件 | 版本 | 许可 |
|---|---|---|
| Spring Boot / Spring Framework | 3.2.5 | Apache-2.0 |
| Spring Security | 6.2.x | Apache-2.0 |
| MyBatis-Plus | 3.5.5 | Apache-2.0 |
| Druid | 1.2.23 | Apache-2.0 |
| Caffeine | 3.x | Apache-2.0 |
| Bouncy Castle (`bcprov-jdk18on`) | 1.78.1 | MIT 风格（Bouncy Castle License） |
| jjwt | 0.12.5 | Apache-2.0 |
| Apache POI (`poi-ooxml`) | 5.2.5 | Apache-2.0 |
| FastExcel | 1.3.0 | Apache-2.0 |
| PostgreSQL JDBC | 42.x | BSD-2-Clause |
| SpringDoc OpenAPI | 2.6.0 | Apache-2.0 |
| Lombok | 1.18.x | MIT |
| Testcontainers | 1.19.8 | MIT |

### 前端

| 组件 | 版本 | 许可 |
|---|---|---|
| Vue | 3.4.x | MIT |
| Vue Router | 4.3.x | MIT |
| Pinia | 2.1.x | MIT |
| Element Plus / icons | 2.7.x | MIT |
| ECharts | 6.x | Apache-2.0 |
| axios | 1.6.x | MIT |
| exceljs | 4.4.x | MIT |
| jsPDF | 4.x | MIT |
| html2canvas | 1.4.x | MIT |
| Vite | 5.x | MIT |
| TypeScript | 5.4.x | Apache-2.0 |
| Vitest | 2.x | MIT |
| Playwright | 1.61.x | Apache-2.0 |

## 三、生成权威清单的命令

概览表会随依赖升级而过期。对外发布前，建议用工具重新生成一份：

**后端（Maven）**

```bash
cd backend
mvn org.codehaus.mojo:license-maven-plugin:2.4.0:aggregate-add-third-party \
    -Dlicense.outputDirectory=target \
    -Dlicense.thirdPartyFilename=THIRD-PARTY-BACKEND.txt
cat target/THIRD-PARTY-BACKEND.txt
```

**前端（npm）**

```bash
cd frontend
npx license-checker --summary --production
npx license-checker --json --production > ../THIRD-PARTY-FRONTEND.json
```

生成后请人工确认：有没有出现 `GPL`、`AGPL`、`SSPL`、`BUSL` 之类的**传染性或
非商用许可**。如果有，要么替换该组件，要么确认你的使用方式符合其条款。

## 四、分发时的义务清单

对外交付（无论是开源版还是商业版）时，请确保：

- [ ] 保留本文件与 `NOTICE`；
- [ ] 保留各依赖 jar 内的 `META-INF/LICENSE`、`NOTICE` 原始文件，不要裁剪；
- [ ] 发布物中**不含** Oracle JDBC 驱动；
- [ ] 若修改了任何 MPL / LGPL 组件的源码，公开对应修改；
- [ ] 前端构建产物中保留许可证注释（Vite 默认会保留 `@license` 注释）。
