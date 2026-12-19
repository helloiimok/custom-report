# syntax=docker/dockerfile:1

# ── 构建阶段 ──
FROM maven:3.9-eclipse-temurin-21 AS builder
WORKDIR /build

ARG BUILD_VERSION=dev
ARG VCS_REF=unknown
ARG SOURCE_URL=https://github.com/helloiimok/custom-report

# 使用镜像内固定的阿里云镜像源，避免容器直连中央仓库超时。
COPY docker/maven-settings.xml /root/.m2/settings.xml

# 先复制 pom.xml 利用 Docker 缓存
COPY pom.xml .

# 复制源码并构建
#
# 说明：不再单独跑 dependency:go-offline。
# BuildKit 的 cache mount 已经把 /root/.m2/repository 持久化在宿主上，
# 依赖解析结果本身就会被复用；go-offline 只是额外做一遍全量解析，
# 让构建时间翻倍，而且它解析插件依赖（spring-boot-buildpack-platform）
# 是最容易超时失败的一步。
COPY src ./src
COPY lib ./lib
ARG MAVEN_PROFILE=
RUN --mount=type=cache,target=/root/.m2/repository \
    mvn -B -q -Dmaven.wagon.http.retryHandler.count=3 package -DskipTests ${MAVEN_PROFILE}

# ── 运行阶段 ──
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app

ARG BUILD_VERSION=dev
ARG VCS_REF=unknown
ARG SOURCE_URL=https://github.com/helloiimok/custom-report

# Apply Alpine security updates before the image is scanned and published.
#
# dl-cdn.alpinelinux.org 在 CI 上出现过 TLS 失败（
# "WARNING: fetching ...: TLS: unspecified error" → "Not continuing due to
# stale/unavailable repositories"），导致镜像构建中断。改用阿里云镜像，
# 与构建阶段的 Maven 镜像保持一致，保证构建可重复。
RUN set -eux; \
    sed -i 's#https\?://dl-cdn.alpinelinux.org#https://mirrors.aliyun.com#g' /etc/apk/repositories; \
    apk upgrade --no-cache

LABEL org.opencontainers.image.title="CustomReport" \
      org.opencontainers.image.description="Dynamic report platform backend" \
      org.opencontainers.image.version="${BUILD_VERSION}" \
      org.opencontainers.image.revision="${VCS_REF}" \
      org.opencontainers.image.source="${SOURCE_URL}" \
      org.opencontainers.image.licenses="AGPL-3.0-only"

# 创建非 root 用户
RUN addgroup -S app && adduser -S app -G app

# 复制 jar
COPY --from=builder /build/target/*.jar app.jar

# 地图底图数据：GeoService 从 app.geo.dir（默认 ./geo-data）读取。
COPY geo-data ./geo-data

# 上传目录：应用默认 app.upload.dir=./uploads，即 /app/uploads。
# /app 由 root 创建，运行期以 app 用户 mkdir 会失败（表现为上传接口 500
# 「无法创建租户文件目录」），所以这里提前建好并交给 app。
RUN mkdir -p /app/uploads && chown -R app:app /app/uploads

# 切换到非 root 用户
USER app

EXPOSE 18089

ENTRYPOINT ["sh", "-c", "exec java ${JAVA_OPTS:--Xms256m -Xmx1024m} -jar app.jar"]
