# Journal Server 同机生产部署

本目录定义 Journal 后端在现有生产服务器上的独立服务目录。

## 拓扑

- Jenkins：复用现有 NAS Jenkins。
- 镜像：复用 `ccr.ccs.tencentyun.com/jiyun-walnut/jiyun-walnut-api`，使用独立
  `journal-prod-*` 标签。
- 应用容器：`journal-api`，只监听 `127.0.0.1:18082`。
- 数据层：复用服务器现有 `jiyun-walnut-prod` 项目的 MySQL/Redis。
- MySQL：独立数据库 `journal`，独立账号 `journal_app`。
- Redis：现有实例 DB 3。
- Docker 网络：加入现有外部网络 `walnut-prod-net`。
- HTTPS：宝塔 Nginx 将 `journal.jishicode.com/api/` 代理到 `127.0.0.1:18082/api/`。

## 首次准备

1. 在服务器创建 `/srv/journal-prod`。
2. 复制本目录的 `docker-compose.yml`、部署脚本和 `.env.example`。
3. 创建 `.env`，权限设置为 `600`，填写数据库、Redis、JWT、AI、短信和七牛凭据。
4. 在共享 MySQL 中创建数据库和最小权限账号：

   ```sql
   CREATE DATABASE IF NOT EXISTS journal
     CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;
   CREATE USER IF NOT EXISTS 'journal_app'@'%'
     IDENTIFIED BY '<独立强密码>';
   GRANT ALL PRIVILEGES ON journal.* TO 'journal_app'@'%';
   ```

5. 确认 `walnut-prod-net` 存在且 MySQL/Redis 服务名分别为 `mysql`、`redis`。
6. 安装 `jenkins-deploy-entrypoint.sh` 为 `journal-deploy` 用户的受限 SSH command。
7. 配置 `journal.jishicode.com` 的 Nginx 和证书。

## 数据库迁移

生产 Profile 启用 Flyway：

- 版本 SQL 位于 `src/main/resources/db/migration`。
- 首次空库执行 `V1__baseline.sql`。
- 后续数据库变更新增 `V2__...sql`、`V3__...sql`，不得修改已执行版本。
- `docs/schema.sql` 继续作为本地完整建表参考，必须与迁移同步。

## 发布

Jenkins 构建不可变标签：

```text
journal-prod-<BUILD_NUMBER>-<12位Git SHA>
```

服务器受限入口只接受：

```text
registry-login <numeric-tcr-username>
deploy journal-api <immutable-production-tag>
```

部署脚本会：

1. 备份共享 MySQL 中的 `journal` 数据库。
2. 原子更新 `.env` 镜像标签。
3. 只重建 `journal-api`。
4. 等待 Docker healthy 和 `/api/system/version` 返回成功。
5. 失败时恢复旧镜像；Flyway 迁移不自动回退。
