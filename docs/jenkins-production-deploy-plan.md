# Journal Server Jenkins 与同机生产部署方案

状态：部署准备方案，尚未执行

目标：复用现有 Jenkins 和生产服务器，为 `journal-server` 建立独立的构建、镜像发布、
部署、健康检查和回滚链路。

## 1. 当前情况

已有资产：

- Jenkins 已能构建 `jiyun-walnut-api` 并推送腾讯云 TCR。
- 生产服务器上已经运行 `jiyun-walnut` API/Web、MySQL、Redis 和宝塔 Nginx。
- API/Web 已占用宿主机回环端口 `18080/18081`。
- 服务器已有 TCR 登录凭据和受限 SSH 部署方式可参考。

当前 `journal-server` 缺口：

- 尚无 Jenkinsfile。
- 尚无生产服务器部署目录和受限 SSH 入口。
- Docker Compose 当前会新建自己的 MySQL、Redis 和后端服务，适合独立机器，不适合直接叠加到现有服务器。
- Dockerfile 没有健康检查、非 root 用户和 OOM 立即退出参数。
- 生产环境变量模板缺少 Qwen/DashScope 实时语音配置。
- `docs/schema.sql` 只在全新 MySQL 数据目录初始化，不能用于已有数据库的持续升级。
- `journal.jishicode.com` 已解析到生产服务器 `62.234.16.157`，待配置独立 Nginx 站点与证书。
- Flutter 当前 `baseUrl` 仍指向本地地址，正式包需要切换到生产域名。
- 部署相关文件目前仍未提交。

## 2. 推荐部署拓扑

复用同一台服务器和同一套 Jenkins，但记账服务保持独立目录、镜像、数据库和域名。

```text
NAS Jenkins
  -> mvn test
  -> docker build journal-server:prod-<build>-<sha>
  -> push 腾讯云 TCR
  -> 受限 SSH
  -> /srv/journal-prod/deploy-service.sh
  -> docker compose 只更新 journal-api

宝塔 Nginx
  -> https://journal.jishicode.com/api/
  -> 127.0.0.1:18082/api/
  -> journal-api:5666

共享数据层
  -> 现有 MySQL：独立数据库 journal + 最小权限用户 journal_app
  -> 现有 Redis：独立 DB 3 + 独立前缀
```

建议端口：

- Journal 后端服务：`127.0.0.1:18082:5666`
- 不开放 `5666/3306/6379` 公网端口。

建议服务器目录：

```text
/srv/journal-prod/
  docker-compose.yml
  .env
  deploy-service.sh
  backup-database.sh
  jenkins-deploy-entrypoint.sh
```

## 3. 数据层选择

### 推荐：复用现有 MySQL/Redis

理由：

- 同一台 4C8G 服务器再启动一套 MySQL/Redis 会额外占用内存和磁盘。
- 备份、监控和升级入口会变得重复。
- 当前业务量不需要独立数据库实例。

需要做：

1. 创建数据库 `journal`。
2. 创建独立用户 `journal_app`，只授权 `journal.*`。
3. Redis 继续使用现有实例，Journal 使用 DB 3。
4. Journal 后端容器加入现有 `walnut-prod-net` Docker 网络，访问服务名 `mysql`、`redis`。
5. 不读取或复用 Jiyun 的业务数据。

如果后续出现明显资源、合规或故障隔离需求，再拆独立数据库实例。

## 4. 数据库迁移

这是上线前的关键缺口。

当前 `docker-entrypoint-initdb.d/schema.sql` 只在数据卷为空时执行。共享已有 MySQL 时不会自动运行，
后续代码新增表也无法自动升级。

推荐在首次生产发布前接入 Flyway：

- 将现有 `docs/schema.sql` 转换为 `V1__baseline.sql`。
- 后续 `docs/migrations/*.sql` 使用 `V2__...sql`、`V3__...sql`。
- 应用启动前自动迁移，迁移失败则容器不启动。
- 每次 API 部署前先备份 `journal` 数据库。
- Flyway 只向前迁移；破坏性变更必须单独设计数据回滚。

不建议在生产部署脚本里自行实现迁移版本表，容易重复造 Flyway 且难以处理失败场景。

## 5. 仓库需要新增

建议新增：

```text
Jenkinsfile
deploy/prod/docker-compose.yml
deploy/prod/.env.example
deploy/prod/deploy-service.sh
deploy/prod/backup-database.sh
deploy/prod/jenkins-deploy-entrypoint.sh
deploy/prod/nginx-journal.conf.example
```

同时调整：

- `Dockerfile`：非 root 用户、HEALTHCHECK、SIGTERM、OOM 退出。
- `docker-compose.yml`：明确是本地开发模板，避免误当生产部署文件。
- `.env.example`：补 `DASHSCOPE_API_KEY`、`DASHSCOPE_WORKSPACE_ID`。
- `application-prod.yml`：确认 Qwen 实时语音配置可由环境变量覆盖。
- Flutter 生产构建使用 `https://journal.jishicode.com/api`。

## 6. Jenkins 配置

建议新建 Job：

```text
journal-server-production
```

如果后续需要预发布，再增加：

```text
journal-server-test
```

流水线阶段：

1. Checkout 当前 `main`。
2. `mvn test`。
3. 构建 Docker 镜像。
4. 推送不可变标签：

   ```text
   prod-<BUILD_NUMBER>-<12位Git SHA>
   ```

5. 通过 SSH 调用受限部署入口：

   ```text
   deploy journal-api <immutable-tag>
   ```
6. 部署失败时恢复上一个镜像标签。

Jenkins 可复用：

- Jenkins Agent：现有 NAS 构建环境。
- TCR：`ccr.ccs.tencentyun.com`。
- TCR 凭据：现有 `tencent-tcr-publish`。

需要新增：

- 复用现有 `.../jiyun-walnut-api` TCR 仓库，并使用独立 `journal-prod-*` 标签。
- 新生产部署 SSH 凭据，或者复用现有 SSH 凭据但配置独立的 `authorized_keys` restricted command。
- 确认远程账号只允许 `registry-login` 和 `deploy journal-api <tag>`。

不建议让 Journal Jenkins Job 复用 Jiyun 的 `deploy api <tag>` 命令。

## 7. 服务器首次准备

需要由服务器管理员完成：

1. 确认 `18082` 未被占用。
2. 创建 `/srv/journal-prod`，权限只授予部署用户。
3. 将生产 Compose、脚本和 `.env.example` 同步到目录。
4. 创建 `.env`，权限 `600`，填写所有生产 Secret。
5. 创建 MySQL 数据库和最小权限用户。
6. 将 Journal 后端容器接入 `walnut-prod-net`。
7. 安装受限 SSH 公钥和部署脚本入口。
8. 确认服务器有足够内存；Journal 后端服务建议内存上限 `768m~1g`。

## 8. Nginx 与 HTTPS

为 `journal.jishicode.com` 配置：

```nginx
location /api/ {
    proxy_pass http://127.0.0.1:18082/api/;

    proxy_set_header Host $host;
    proxy_set_header X-Real-IP $remote_addr;
    proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
    proxy_set_header X-Forwarded-Proto https;

    proxy_buffering off;
    proxy_cache off;
    proxy_read_timeout 300s;
    client_max_body_size 12m;
}
```

说明：

- `proxy_buffering off` 用于 AI SSE 流式接口。
- `client_max_body_size 12m` 用于行程截图 multipart 上传。
- `X-Forwarded-For` 用于短信和 AI 接口的 IP 频控。
- `journal.jishicode.com` 已解析到本机，需要配置独立 Nginx 站点与证书。
- 检查证书是否有效，并先执行 `nginx -t` 再 reload。

## 9. 环境变量

至少包括：

- `MYSQL_HOST/MYSQL_PORT/MYSQL_DB/MYSQL_USER/MYSQL_PASSWORD`
- `REDIS_HOST/REDIS_PORT/REDIS_PASSWORD`
- `JWT_SECRET_KEY`
- `SMS_PROVIDER`
- `ALIYUN_SMS_AK/SK/SIGN/TEMPLATE`
- `DEEPSEEK_KEY`
- `DASHSCOPE_API_KEY`
- `DASHSCOPE_WORKSPACE_ID`
- `QINIU_AK/SK/BUCKET/ENDPOINT/REGION/DOMAIN`

要求：

- `.env` 不提交 Git。
- Jenkins 日志不打印 Secret。
- 数据库和 Redis 使用独立账号/库号。
- 生产禁止 `SMS_PROVIDER=dev`。

## 10. 备份与回滚

每次 API 部署前：

1. 使用共享 MySQL 容器执行 `mysqldump journal`。
2. 生成 gzip 文件并校验压缩完整性。
3. 文件权限 `600`。
4. 备份到服务器数据盘和至少一个服务器外位置。

镜像回滚：

- 部署脚本保存旧镜像标签。
- 健康检查失败时恢复旧镜像并重建 Journal 后端容器。
- Flyway 迁移不随镜像自动回滚。
- 破坏性数据库变更必须提前单独备份并设计恢复方案。

## 11. 健康检查

建议 Docker HEALTHCHECK：

```text
GET /api/system/version
```

部署成功必须同时满足：

- 容器处于 healthy。
- Spring Boot 日志出现 `Started JournalApplication`。
- `journal.jishicode.com/api/system/version` 返回 200。
- 未带 Token 请求受保护接口返回业务鉴权错误，而不是 502。

## 12. 上线顺序

1. 完成部署文件和 Docker 安全配置。
2. 接入 Flyway，验证空库初始化和已有库迁移。
3. 在服务器创建数据库、网络、目录和 Secrets。
4. 手工部署首个镜像，验证容器和日志。
5. 配置 `journal.jishicode.com` Nginx/HTTPS。
6. 建立 Jenkins 发布 Job。
7. 验证一次完整 Jenkins 发布和一次镜像回滚。
8. Flutter 切换生产 Base URL 后进行真机验收。

## 13. 需要你确认

- 生产服务器是否就是 `62.234.16.157` / ZeroTier `192.168.192.206`。
- 是否同意 Journal 复用现有 MySQL/Redis，而不是启动第二套容器。
- 域名固定为 `journal.jishicode.com`。
- 端口是否使用 `18082`。
- TCR 镜像仓库使用哪个命名空间和仓库名。
- 是否现在先接 Flyway，还是首次上线前单独处理迁移。
