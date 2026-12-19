#!/bin/sh
# 按 NGINX_ENABLE_HTTPS 选择生效的配置。
# HTTP 模式不生成 443 块，因此没有证书时也能启动。
set -eu
DIR="/etc/nginx/templates"
OUT="/etc/nginx/conf.d"

if [ "${NGINX_ENABLE_HTTPS:-true}" = "false" ]; then
  echo "[entrypoint] HTTP 模式：使用 80 端口，443 块不生成"
  rm -f "$OUT/default.conf"
  envsubst '${BACKEND_UPSTREAM} ${SERVER_NAME} ${ALLOWED_EMBED_ORIGINS}' \
    < "$DIR/http.conf.template" > "$OUT/default.conf"
else
  echo "[entrypoint] HTTPS 模式：启用 80 跳转 + 443 服务"
  envsubst '${BACKEND_UPSTREAM} ${SERVER_NAME} ${NGINX_SSL_CERTIFICATE} ${NGINX_SSL_CERTIFICATE_KEY} ${ALLOWED_EMBED_ORIGINS}' \
    < "$DIR/default.conf.template" > "$OUT/default.conf"
fi
