# AGENT.md

面向在本仓库中工作的 AI 编码代理。人类读者可参考 [README.md](README.md)。

## 项目定位

「好享记账」（journal-server）是 Flutter AI 记账 App 的后端。单人/多人共享账本、收支记账、自然语言记账解析（大模型）、图表统计、Excel 导出、手机号/微信/Apple 登录。

## 技术栈

| 层 | 选型 |
| --- | --- |
| 运行时 | Java 17（pom 的 `java.version`），实测 JDK 21 可编译运行 |
| 框架 | Spring Boot 3.3.4 / Spring MVC / Jakarta EE 10 |
| 持久化 | MySQL 8 + MyBatis（XML mapper）+ PageHelper 2.1.0 |
| 缓存 | Redis（`spring.data.redis`，**database 3**） |
| 鉴权 | JWT（jjwt 0.9.1，HS256） |
| 外部服务 | 腾讯云 SMS / COS、DeepSeek（大模型 + TTS）、微信开放平台、Apple 登录 |
| 工具 | Lombok、Hutool、Fastjson2、okhttp3、Jieba、EasyExcel |

## 常用命令

```bash
# 编译（最快的正确性检查，约 20s）
mvn -B -DskipTests compile

# 跑单元测试（只有一个 Spring 上下文加载测试）
mvn -B test

# 启动
mvn -B spring-boot:run

# 打包运行
mvn -B -DskipTests package
java -jar target/journal-0.0.1-SNAPSHOT.jar
```

服务地址：`http://127.0.0.1:5666/api`（`server.port=5666` + `context-path=/api`）。
存活检查：`curl http://127.0.0.1:5666/api/system/version` → `{"code":0,"msg":"success","data":"0.0.1"}`。

## 运行前提

1. **MySQL 8 + Redis 必须可用**（本地开发：`docker run -p 3306:3306 -e MYSQL_ROOT_PASSWORD=... mysql:8`，`docker run -p 6379:6379 redis:7`）。
2. **本仓库不包含建表 SQL**，schema 需按代码自行创建，涉及表：
   - `users`（主键 `id`，业务键 `user_id`；`openid`/`union_id`/`apple_id`/`telephone`、`current_activity_id`、AI 人设字段 `opening_statement`/`salutation`/`relationship`/`personality`）
   - `activity`（`activity_id`、`activity_name`、`budget`、`remaining_budget`、`activated`、`user_id`）
   - `activity_user_rel`（`activity_id`、`user_id`，账本成员关系）
   - `expense`（`expense_id`、`type`、`price`、`label`、`positive`、`user_id`、`activity_id`、`expense_time`）
   - `user_log`（`user_id`、`create_time`、`duration`、`http_method`、`params`、`function_name`、`url`、`ip`）
   - `system_config`（含 `user_id = 'system'` 一批配置行）
   列名以 `mapper/*.xml` 与 `model/` 为准，数据库使用下划线命名。
3. **`application-test.yml` 全是占位符**（`jdbc:mysql://[url:port]/journal`、`username`、`password`、`secretKey`、`deepseekKey`、`appleKey`、腾讯云/微信 key）。至少要改数据源与 `jwt.secretKey` 才能登录、记一笔账。
4. **本地真实配置放 `config/application-local.yml`**（仓库根目录，已被 `.gitignore` 忽略）。`application.yml` 里 `spring.profiles.active: test,local`，Spring Boot 会自动加载 `file:./config/application-local.yml` 并覆盖 `application-test.yml` 的占位符 —— **不需要任何环境变量**，`mvn spring-boot:run` 直接就能跑。该目录不存在时（CI/生产）自动忽略。
   **不要把真实密钥写进 `application.yml` / `application-test.yml`**：这两个文件被 git 跟踪，且本仓库是公开的，key 一提交就永久留在 history 里。

## 配置键

| 键 | 用途 | 缺失后果 |
| --- | --- | --- |
| `spring.datasource.*` | MySQL 连接（库名 `journal`，`Asia/Shanghai`） | 所有查库接口 500 |
| `spring.data.redis.*` | Redis，默认 `127.0.0.1:6379`，db 3 | 短信验证码登录、登录限流失效 |
| `jwt.secretKey` / `jwt.*ExpireTime` / `jwt.issuer` | 签发/校验 token | 无法登录 |
| `deepseek.key` | DeepSeek 自然语言记账、夸夸、问候、TTS | `/ai/**` 相关接口失败 |
| `deepseek.base-url` / `deepseek.model` | DeepSeek 端点与模型，默认 `deepseek-flash` | 用了不存在的模型名会 404 |
| `tencent.sms.*` | 登录短信下发 | 收不到验证码 |
| `tencent.cloud.*` | COS 头像上传临时凭证 | 头像上传失败 |
| `wechat.open.*` | 微信登录 | 微信登录失败 |
| `apple.key` | Apple 登录校验 | Apple 登录失败 |

## 接口约定

- 统一返回 `com.uuorb.journal.controller.vo.Result`：`{"code":0,"msg":"success","data":...}`；`code != 0` 即失败，错误码见 `constant/ResultStatus`。
- **鉴权头是裸 JWT**：`Authorization: <token>`，不是 `Bearer <token>`（见 `interceptor/AuthInterceptor`）。
- 方法上标注 `@Authorization` 才校验 token；`@Admin` 校验管理员角色；`@UserId String userId` 由 `UserIdResolver` 从 token 注入用户 ID。未标注的接口公开。
- 登录：`POST /user/login`（telephone + code，code 存在 Redis）、`/user/login/wechat`、`/user/login/apple`；发码 `POST /user/login/smsCode`。
- 业务接口：`/activity/**`（账本）、`/expense/**`（账单）、`/charts/**`（统计、Excel 导出）、`/ai/**`（自然语言记账/夸夸/问候/TTS，**生图暂未接入**，`/ai/image` 返回 805）、`/tencent/cos/credential`（上传凭证）、`/system/config/all`。

## 代码结构

```
src/main/java/com/uuorb/journal/
├── JournalApplication.java     启动类
├── controller/                 按资源分包的 REST 接口（含 query/vo 子包）
├── service/                    业务逻辑（AiService 接口当前只有 deepseek 一个实现，按名字注入）
├── mapper/                     MyBatis Mapper 接口
├── model/                      实体与 DTO
├── annotation/                 @Authorization @Admin @Log @UserId
├── interceptor/                AuthInterceptor / AdminInterceptor / UserIdResolver
├── config/                     SecurityConfig（拦截器注册）/ RedisConfig / 腾讯云、微信配置
├── aop/LogAspect.java          切 @Log，把请求写入 user_log
├── util/                       TokenUtil / RedisUtil / SMSUtil / KimiUtils / IDUtil …
└── constant/                   ResultStatus、JwtConstant、CacheConstant
src/main/resources/
├── application.yml             公共配置 + 激活 profile
├── application-test.yml        本地/测试覆盖（占位符）
└── mapper/*.xml                SQL 都写在这里
```

## 编码约定

- ORM 走 XML：新增查询请加到 `src/main/resources/mapper/<X>Mapper.xml`，接口放 `mapper/`，`mybatis.mapper-locations` 已按 `classpath*:mapper/*Mapper.xml` 扫描。
- `map-underscore-to-camel-case: true` 已开启，SQL 用下划线列名即可映射到驼峰属性。
- 分页用 PageHelper（`PageHelper.startPage(pageNum, 20)`），`pagehelper.helper-dialect: mysql`。
- 实体用 Lombok（`@Data`/`@Builder`），字段无修饰符的类靠 Lombok 生成访问器，新增字段务必同步 mapper 的 `SELECT`/`INSERT` 列表与 `resultMap`。
- 注释、日志、错误文案为中文；`@Slf4j` 统一用 `log`。
- 金额用 `BigDecimal`（`budget`/`remaining_budget`），`expense.price` 是 `double`；`positive`：`0` 支出、`1` 收入。
- 时间统一 `Asia/Shanghai`，返回给前端时 `@JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")`。
- 业务异常用 `CustomException(ResultStatus)`；项目没有全局 `@ControllerAdvice`，异常会以默认 500 暴露，改动接口时注意显式返回 `Result.error(...)`。

## 已知坑（踩过）

- **没有建表 SQL**：新环境必须先手工建库建表，否则 500。
- **Hikari 懒连接**：MySQL 没起来时应用**照样启动成功**，只有访问接口才会 500 —— 不要用"启动成功"判断环境就绪。
- **`SMSUtil` 必须注册为 Spring bean**：它被 `UserController` 用 `@Autowired` 注入，历史上缺 `@Component` 导致启动报 `No qualifying bean of type 'com.uuorb.journal.util.SMSUtil'`（已在本次提交修复）。新增工具类若被注入，务必加 `@Component` 或 `@Bean`。
- Redis 只用 db 3，且仅用于短信验证码与限流；`RedisConfig` 开了 `@EnableCaching`，序列化用 Jackson 且开启 default typing，改缓存对象时注意类结构兼容。
- **DeepSeek 接入有三个必踩的坑**：① 鉴权头必须带 `Bearer ` 前缀（Kimi 当年接受裸 key）；② 思考模式默认开启，短任务必须显式传 `{"thinking":{"type":"disabled"}}`，否则流式接口会长时间没有任何输出；③ JSON 模式要用标准 `response_format`，且**只能给结构化抽取开**——夸夸/问候这类自由文本开了会把整段回复包成 JSON 字符串。
- **AI 人设字段可为空**：`users.relationship/salutation/personality` 未配置时，`${relationship}` 这类模板占位符会填出「你的角色是，称呼我为，」的空壳 prompt。`DeepSeekService.fill()` 已统一兜底为默认人设，新增带人设的 prompt 请走它。
- `JiebaSegmenter`、`TokenUtil` 等是静态/单例风格工具，`TokenUtil` 由 `TokenSettings` 的 `@PostConstruct` 注入静态字段，改动时序会影响 token 签发。
- 大量 TODO 与注释掉的分支（如 `ExpenseController` 的异常捕获、`AIController` 的归属校验），不要当成已实现逻辑。

## 修改后的验证清单

1. `mvn -B -DskipTests compile` 通过。
2. 需要时 `mvn -B spring-boot:run` 起服务，`curl /api/system/version` 返回 200。
3. 若动了鉴权：未带 token 调 `@Authorization` 接口应返回 `{"code":-1,"msg":"TOKEN失效"}`。
4. 若动了 SQL：确认 mapper XML 里的列与建表语句一致（本项目没有迁移工具兜底）。
