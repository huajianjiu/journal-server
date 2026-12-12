# 生产部署

面向：把后端部署到自己的公网服务器，让 iOS App（以及以后的其他客户端）能访问。

同机复用现有 Jenkins/生产服务器时，请优先使用
[`deploy/prod`](../deploy/prod/README.md) 的独立 Compose 与受限部署入口。根目录
Docker Compose 仅用于独立开发和单机试用。

## 组成

```
docker-compose.yml     MySQL 8 + Redis 7 + 后端（三容器）
Dockerfile             多阶段构建，产出可运行的 jar 镜像
docs/schema.sql        首次启动时由 MySQL 自动执行，建库建表
src/main/resources/application-prod.yml   生产配置，敏感值全部走环境变量
.env.example           环境变量模板
```

正式共享数据库部署使用 Flyway。版本 SQL 位于
`src/main/resources/db/migration`，应用生产 Profile 启动时自动迁移。

## 步骤

### 1. 准备服务器

- 一台能跑 Docker 的公网服务器（2C2G 起步够用）
- 安全组/防火墙**只需要**放行 `22`、`80`、`443`，**不要**对外暴露 5666、3306、6379

### 2. 拉代码并配置

```bash
git clone <你的仓库> journal-server && cd journal-server
cp .env.example .env
vim .env          # 填密码、JWT、DeepSeek、阿里云短信、七牛
```

`JWT_SECRET_KEY` 用 `openssl rand -hex 32` 生成。**不要**把 `.env` 提交进仓库（已在 `.gitignore`）。

### 3. 启动

```bash
docker compose up -d --build
docker compose logs -f app        # 看到 Started JournalApplication 即可
curl http://127.0.0.1:5666/api/system/version
# 期望：{"code":0,"msg":"success","data":"0.0.1"}
```

首次启动 MySQL 会执行 `docs/schema.sql`，自动建库建表。

> `schema.sql` 只在**数据卷为空**时执行一次。要重建数据库：
> `docker compose down -v`（会删数据）。

### 4. HTTPS 反向代理

App 里的 `prodBaseUrl` 是 `https://你的域名/api`，所以要把 `/api` 反代到容器的 5666。

nginx 示例：

```nginx
server {
    listen 443 ssl http2;
    server_name journal.example.com;

    ssl_certificate     /etc/letsencrypt/live/journal.example.com/fullchain.pem;
    ssl_certificate_key /etc/letsencrypt/live/journal.example.com/privkey.pem;

    location /api/ {
        proxy_pass http://127.0.0.1:5666/api/;

        proxy_set_header Host              $host;
        proxy_set_header X-Real-IP         $remote_addr;
        proxy_set_header X-Forwarded-For   $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;

        # ⚠️ 流式接口 /ai/praise/stream、/ai/engel 必须关掉缓冲，否则前端拿到的是
        # 一次性返回的长文本，而不是逐字输出
        proxy_buffering off;
        proxy_cache off;
        proxy_read_timeout 300s;
    }
}
```

证书用 `certbot --nginx` 一条命令即可。

> `IPUtil` 读的是 `X-Forwarded-For`，所以上面的 `proxy_set_header` 不能省——否则
> 短信接口按 IP 的频控会把所有用户当成同一个 IP。

### 5. 把 App 指过来

改 `journal-flutter/lib/config/api_config.dart`：

```dart
static String prodBaseUrl = "https://journal.example.com/api";
```

然后重新打包。

## 验证清单

```bash
# 存活
curl https://journal.example.com/api/system/version

# 鉴权是否生效（未带 token 应返回 TOKEN失效）
curl https://journal.example.com/api/ai/praise?sentence=test

# 短信通道是否配好（未配置会返回 807）
curl -X POST "https://journal.example.com/api/user/login/smsCode?telephone=你的手机号"
```

## 常见问题

**启动成功但接口 500**
Hikari 是懒连接，MySQL 没起来应用照样启动成功。先 `docker compose logs mysql`。

**时间差 8 小时**
MySQL 容器默认 UTC。compose 里已经加了 `--default-time-zone=+08:00`，
JDBC URL 里也有 `forceConnectionTimeZoneToSession=true`，两处都别删。

**流式接口不逐字返回**
nginx 没关 `proxy_buffering`，见上面的配置。

**短信返回 807「短信登录未配置」**
`.env` 里 `SMS_PROVIDER` 或阿里云短信参数为空。检查 `docker compose config` 里的环境变量是否真的传进容器。

**上传图片失败**
七牛用的是 S3 兼容端点（`x-svr: S3ApiV2`），`QINIU_ENDPOINT` 必须是
`https://<bucket>.s3.<region>.qiniucs.com` 这种形式，不是 `upload.qiniup.com`。
