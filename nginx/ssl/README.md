# TLS 证书目录

生产部署时把证书放到本目录，默认文件名如下：

- `fullchain.pem`：服务器证书和完整中间证书链
- `privkey.pem`：与证书匹配的私钥

证书和私钥已被 `.gitignore` 排除，不得提交到 Git。可以通过
`NGINX_SSL_CERTIFICATE` 和 `NGINX_SSL_CERTIFICATE_KEY` 覆盖容器内路径。

挂载目录必须对 Nginx 容器内进程可读。私钥建议由部署系统或密钥管理系统注入，
文件权限设置为 `600`，并建立证书到期监控和轮换流程。
