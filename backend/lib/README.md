# Oracle JDBC 驱动放置目录

这个目录用于存放 **Oracle JDBC 驱动**，但驱动本身**不随本项目分发**。

```
backend/lib/
├── ojdbc8-19.23.0.0.jar          ← 需要你自己下载
├── orai18n-23.5.0.24.07.jar      ← 需要你自己下载
└── README.md
```

## 为什么不能随项目分发

Oracle JDBC 驱动采用 Oracle 专有许可（OTN / Free Use Terms），**不允许**像开源库
那样随产品一起分发。所以：

- 本目录下的 `*.jar` 已被 `.gitignore` 排除，不会进入版本库；
- 打包时 `spring-boot-maven-plugin` 默认 **不把** system 作用域的驱动放进可执行 jar
  （见 `pom.xml` 的 `includeSystemScope=false`）；
- 对外交付的部署包中**不应包含**这两个 jar。

详细说明见仓库根目录的 [THIRD-PARTY-LICENSES.md](../../THIRD-PARTY-LICENSES.md)。

## 怎么获取

从 Oracle 官网获取，并使用你所在单位已获授权的版本：

```
https://www.oracle.com/database/technologies/appdev/jdbc-downloads.html
```

把下载到的 jar 放进本目录，文件名需要与 `pom.xml` 中 `systemPath` 声明的名称一致，
或者自行修改 `pom.xml` 里的路径。

## 什么时候需要它

- **只用 PostgreSQL / MySQL**：不需要本目录下的任何 jar，直接构建即可。
- **需要连接 Oracle**：把驱动放进本目录，然后用下面的方式构建。

### 本地开发调试

`mvn spring-boot:run` 会把 system 作用域的驱动放进运行时 classpath，
所以只要 `backend/lib/` 下有 jar，本地连 Oracle 调试不需要额外操作。

### 构建包含驱动的私有部署包

```bash
cd backend
mvn -Pwith-oracle-driver clean package -DskipTests
```

⚠️ 这样打出的 jar **包含 Oracle 驱动**，只能在你自己或已获 Oracle 授权的环境内部
使用，**不得对外分发**。

### 对外交付（客户需要连 Oracle）

由**使用方自行**从 Oracle 获取驱动并放入本目录后，在他们自己的环境里构建部署包。
这样驱动始终由使用方自己取得，不存在由你再分发的问题。
