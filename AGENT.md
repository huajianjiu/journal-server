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
| 外部服务 | 阿里云短信（号码认证服务）、七牛云对象存储（S3 兼容接口）、DeepSeek（大模型 + TTS）、微信开放平台 |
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
2. **建表 SQL 在 [`docs/schema.sql`](docs/schema.sql)**，幂等，直接执行：`docker exec -i mysql mysql -uroot -p*** < docs/schema.sql`。涉及表：
   - `users`（主键 `id`，业务键 `user_id`；`openid`/`union_id`/`apple_id`/`telephone`、`current_activity_id`、AI 人设字段 `opening_statement`/`salutation`/`relationship`/`personality`）
   - `activity`（`activity_id`、`activity_name`、`budget`、`remaining_budget`、`activated`、`user_id`）
   - `activity_user_rel`（`activity_id`、`user_id`，账本成员关系）
   - `expense`（`expense_id`、`type`、`price`、`label`、`positive`、`user_id`、`activity_id`、`expense_time`）
   - `user_log`（`user_id`、`create_time`、`duration`、`http_method`、`params`、`function_name`、`url`、`ip`）
   - `system_config`（含 `user_id = 'system'` 一批配置行）
   列名以 `mapper/*.xml` 与 `model/` 为准，数据库使用下划线命名。改表结构务必同步 `docs/schema.sql`。
3. **`application-test.yml` 全是占位符**（`jdbc:mysql://[url:port]/journal`、`username`、`password`、`secretKey`、`deepseekKey`、`appleKey`、腾讯云/微信 key）。至少要改数据源与 `jwt.secretKey` 才能登录、记一笔账。
4. **本地真实配置放 `config/application-local.yml`**（仓库根目录，已被 `.gitignore` 忽略）。`application.yml` 里 `spring.profiles.active: test,local`，Spring Boot 会自动加载 `file:./config/application-local.yml` 并覆盖 `application-test.yml` 的占位符 —— **不需要任何环境变量**，`mvn spring-boot:run` 直接就能跑。该目录不存在时（CI/生产）自动忽略。
   **不要把真实密钥写进 `application.yml` / `application-test.yml`**：这两个文件被 git 跟踪，且本仓库是公开的，key 一提交就永久留在 history 里。

## 配置键

| 键 | 用途 | 缺失后果 |
| --- | --- | --- |
| `spring.datasource.*` | MySQL 连接（库名 `journal`，`Asia/Shanghai`） | 所有查库接口 500 |
| `spring.data.redis.*` | Redis，默认 `127.0.0.1:6379`，db 3 | 短信验证码登录、登录限流失效（当前短信登录已注释） |
| `jwt.secretKey` / `jwt.*ExpireTime` / `jwt.issuer` | 签发/校验 token | 无法登录 |
| `deepseek.key` | DeepSeek 自然语言记账、夸夸、问候、TTS | `/ai/**` 相关接口失败 |
| `deepseek.base-url` / `deepseek.model` | DeepSeek 端点与模型，默认 `deepseek-flash` | 用了不存在的模型名会 404 |
| `journal.sms.provider` | 短信通道：`dev` / `aliyun` / `none` | 登录接口返回 807 |
| `qiniu.access-key` / `secret-key` / `bucket` | 七牛 S3 兼容接口的凭据 | 上传票据签发失败 |
| `qiniu.endpoint` / `region` | 形如 `https://<bucket>.s3.cn-east-2.qiniucs.com` 与 `cn-east-2` | 预签名 URL 无效 |
| `qiniu.domain` | 已备案的 CDN 域名，拼公开访问地址 | 图片地址错 |
| `aliyun.sms.access-key-id` / `access-key-secret` | 阿里云 RAM 用户的 AK（建议只授 `AliyunDypnsFullAccess`） | 短信发送失败，日志里有阿里云原始错误 |
| `aliyun.sms.sign-name` / `template-code` | 控制台「赠送签名」「赠送模板」的签名名与模板 Code | 短信发送失败 |
| `aliyun.sms.template-param` | 模板变量，必须含 `##code##` 占位阿里云才能代为校验；**赠送模板 100001 有两个变量：`code` 和 `min`**，漏传会报 `isv.INVALID_PARAMETERS 请检查模板内容与模板参数是否匹配` | 短信发送失败 |
| `tencent.sms.*` | 登录短信下发 —— **暂未使用**（短信登录已注释） | 无影响 |
| `tencent.cloud.*` | COS 头像上传临时凭证 | 头像上传失败 |
| `tencent.wechat.open.appid` / `.secret` | 微信登录（唯一开放的登录方式，需填自己的开放平台应用） | 微信登录失败 |
| `apple.key` | Apple 登录校验 —— **暂未使用**（Apple 登录已注释） | 无影响 |

## 接口约定

- 统一返回 `com.uuorb.journal.controller.vo.Result`：`{"code":0,"msg":"success","data":...}`；`code != 0` 即失败，错误码见 `constant/ResultStatus`。
- **鉴权头是裸 JWT**：`Authorization: <token>`，不是 `Bearer <token>`（见 `interceptor/AuthInterceptor`）。
- 方法上标注 `@Authorization` 才校验 token；`@Admin` 校验管理员角色；`@UserId String userId` 由 `UserIdResolver` 从 token 注入用户 ID。未标注的接口公开。
- 登录：**生产用手机号 + 验证码** `POST /user/login` / `POST /user/login/smsCode`。短信走阿里云**号码认证服务·短信认证**（`SendSmsVerifyCode` / `CheckSmsVerifyCode`），个人实名即可开通，不需要企业资质和签名报备 —— 这是目前唯一对个人开发者可行的登录通道。
- 短信通道由 `journal.sms.provider` 选择：`dev`（本地，不发短信，验证码固定为 `journal.sms.dev-code`，默认 `1234`）/ `aliyun`（阿里云短信认证）/ `none`（默认，接口返回 807「短信登录未配置」）。实现见 `SmsService` 与 `DevSmsService` / `AliyunSmsService`。**生产绝不能配 dev**，那等于谁都能用 1234 登录。
- 微信登录 `POST /user/login/wechat` 代码保留，但个人主体接不了：个人只能创建「个人测试型移动应用」，前提是名下有一个已发布、已备案、上线满 30 天、累计用户 ≥ 100 的小程序。
- Apple 登录 `/user/login/apple` 已下线（需付费开发者账号），实现保留在 `UserService.loginWithApple()`。
- **AI 接口都要 `@Authorization` 且校验账本归属**：`/ai/format`、`/ai/tts`、`/ai/engel/{activityId}` 走 `hasQueryPermission()`。这几个接口会消耗付费 API 额度，新增 AI 接口时务必先鉴权、再校验 `activityId` 是否属于当前用户，否则等于把余额暴露在公网上。
- 业务接口：`/activity/**`（账本）、`/expense/**`（账单）、`/charts/**`（统计、Excel 导出）、`/ai/**`（自然语言记账/夸夸/问候/TTS，**生图暂未接入**，`/ai/image` 返回 805）、`/qiniu/upload-token`（七牛上传票据）、`/system/config/all`。
- **上传走客户端直传**：`/qiniu/upload-token` 返回 S3 预签名 PUT URL，客户端 PUT 文件字节上去，图片不经过服务器。对象键由服务端生成 `journal/<prefix>/<userId>/<uuid>.png`，客户端只能选 prefix。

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
├── exception/                  CustomException + GlobalExceptionHandler（全局异常收敛为 Result）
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
- 业务异常用 `CustomException(ResultStatus)`；`exception/GlobalExceptionHandler` 是全局 `@RestControllerAdvice`：业务异常 → HTTP 200 + `Result` 业务码，未捕获异常 → 500 + `GENERAL_ERROR`，Spring MVC 自身的 404/405/400 原样透传。改动接口时仍建议显式返回 `Result.error(...)`。

## 已知坑（踩过）

- **建表 SQL 的权威版本是 `docs/schema.sql`**：改了 mapper XML 或 model 字段，记得同步它，否则新环境建出来的表会缺列。
- **Hikari 懒连接**：MySQL 没起来时应用**照样启动成功**，只有访问接口才会 500 —— 不要用"启动成功"判断环境就绪。
- **`SMSUtil` 必须注册为 Spring bean**：它被 `UserController` 用 `@Autowired` 注入，历史上缺 `@Component` 导致启动报 `No qualifying bean of type 'com.uuorb.journal.util.SMSUtil'`。新增工具类若被注入，务必加 `@Component` 或 `@Bean`。
- **七牛用的是 S3 兼容接口，不是标准 Kodo**：端点是 `<bucket>.s3.<region>.qiniucs.com`，响应头 `x-svr: S3ApiV2`。上传要用 **SigV4 预签名 PUT URL**，不是 `uploadToken` + form 表单；两者容易搞混，实测 token 那套在这个端点根本用不了。
- **预签名 PUT 只签 `host` 头，payload 用 `UNSIGNED-PAYLOAD`**：客户端 PUT 原始字节即可，不要改成 multipart 表单（会让签名/请求体不匹配）。
- **凭证泄露提醒**：`access-key` / `secret-key` 只放 `config/application-local.yml`（已 gitignore），不要写进 `application-test.yml` 或贴到聊天里；一旦外泄请立刻在七牛控制台重置。
- **`SMSUtil` 与腾讯云短信已废弃**：短信改走阿里云号码认证服务（`AliyunSmsService`），`SMSUtil` 只剩代码与 `tencent.sms.*` 配置，无调用方，不要再用。Apple 登录同理，`loginWithApple` 无调用方。
- **阿里云验证码的校验结果只看 `Model.VerifyResult`**：接口返回 `Success=true` 只代表调用成功，不代表验证码正确。`AliyunSmsService.verifyLoginCode` 已处理，别改成只看 Success。
- **阿里云校验失败时是抛异常而不是返回 UNKNOWN**：验证码错误/过期/未发送时返回 HTTP 400 并抛 `TeaException`，按 statusCode==400 当正常业务分支处理即可，其余才是配置问题。
- **`aliyun.sms.return-verify-code` 只用于本地联调**：打开后阿里云会把明文验证码回传、日志里能直接看到。生产必须 false。
- **赠送模板 100001 的真实内容**：`您的验证码为${code}。尊敬的客户，以上验证码${min}分钟内有效，请注意保密，切勿告知他人。` —— 两个变量都要传，`min` 漏了直接报参数不匹配。
- Redis 只用 db 3，且仅用于短信验证码与限流；`RedisConfig` 开了 `@EnableCaching`，序列化用 Jackson 且开启 default typing，改缓存对象时注意类结构兼容。
- **DeepSeek 接入有三个必踩的坑**：① 鉴权头必须带 `Bearer ` 前缀（Kimi 当年接受裸 key）；② 思考模式默认开启，短任务必须显式传 `{"thinking":{"type":"disabled"}}`，否则流式接口会长时间没有任何输出；③ JSON 模式要用标准 `response_format`，且**只能给结构化抽取开**——夸夸/问候这类自由文本开了会把整段回复包成 JSON 字符串。
- **AI 人设字段可为空**：`users.relationship/salutation/personality` 未配置时，`${relationship}` 这类模板占位符会填出「你的角色是，称呼我为，」的空壳 prompt。`DeepSeekService.fill()` 已统一兜底为默认人设，新增带人设的 prompt 请走它。
- `JiebaSegmenter`、`TokenUtil` 等是静态/单例风格工具，`TokenUtil` 由 `TokenSettings` 的 `@PostConstruct` 注入静态字段，改动时序会影响 token 签发。
- **`@Log` 切面曾会把目标方法执行两遍**：`LogAspect` 的 catch 分支里误调了第二次 `pjp.proceed()`，记账类接口一旦抛异常就会重复落库，还会把异常吞掉让 `GlobalExceptionHandler` 收不到。已改为记录日志后原样抛出，改这个切面时务必保持"只 proceed 一次"。
- 仍有 TODO 与注释掉的分支（如 `ExpenseController` 的部分异常处理），不要当成已实现逻辑。

## 修改后的验证清单

1. `mvn -B -DskipTests compile` 通过。
2. `mvn -B test` 通过（目前只有一个 Spring 上下文加载测试）。
3. 需要时 `mvn -B spring-boot:run` 起服务，`curl /api/system/version` 返回 200。
4. 若动了鉴权：未带 token 调 `@Authorization` 接口应返回 `{"code":-1,"msg":"TOKEN失效"}`；动了账本相关接口，还要用第二个账号验证越权已被拦住。
5. 若动了 SQL：确认 mapper XML、`docs/schema.sql` 与
   `src/main/resources/db/migration` 一致。生产 Profile 使用 Flyway，本地继续使用 `schema.sql`。
