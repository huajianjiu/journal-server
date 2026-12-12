# Journal API 功能补齐路线

更新时间：2026-12-12

这份文档从用户功能而不是 Controller 分类出发，记录 Flutter 已实现的功能、对应服务端接口、
当前缺口、数据依赖和建议交付顺序。原始接口盘查明细见
[`frontend-api-gap.md`](./frontend-api-gap.md)。

## 状态约定

| 标记 | 含义 |
| --- | --- |
| ✅ | 当前服务端已有，且主流程可用 |
| ⚠️ | 路由存在，但字段、筛选或行为与前端不完全一致 |
| ❌ | 服务端不存在，当前会 404 |
| ⛔ | 前端功能开关关闭，暂不恢复 |

后续每次只处理一个功能批次，完成接口、鉴权、数据表、测试和前端联调后再进入下一个功能。

## 功能总览

| 功能 | 前端入口 | 服务端状态 | 主要缺口 |
| --- | --- | --- | --- |
| 手机号登录 | 登录页、验证码页 | ✅ | 无 |
| 邮箱验证码登录 | 登录页切换邮箱模式 | ❌ | `/user/login/emailCode` |
| 微信/Apple 登录 | 登录页 | 微信路由存在但配置未完成；Apple 关闭 | 不纳入当前补齐范围 |
| 推送设备注册 | TPNS 注册成功回调 | ❌ | `/user/device` |
| 当前账本与账本切换 | 首页、账本列表 | ✅ | 本轮已补 `/activity/list/all` |
| 创建、修改、退出账本 | 创建/加入账本页 | ✅ | 无 |
| 手工记账与账单编辑 | 记账弹窗、账单详情 | ✅ | 无 |
| AI 记账 | 首页记账页 | ✅ | `/ai/format` 可用 |
| AI 自然语言兜底聊天 | 首页记账页 | ✅ | `/ai/chat` 使用用户 AI 人设，按用户限流且不写账单 |
| 实时语音识别 | AI聊天与旅行面板 | ✅ | 阿里云百炼 `qwen3-asr-flash-realtime`，后端仅签发临时 Token |
| 自动分类 | 账单编辑 | ✅ | `/ai/type` 已支持内置与自定义分类 |
| 账单关键字搜索 | 当前账本账单列表 | ✅ | 本轮已补 keyword 分页筛选 |
| 自定义分类 | 记账分类选择器 | ✅ | 3 个自定义分类接口已补齐 |
| 按分类/日期读取账单 | 图表与小票 | ✅ | 2 个账单筛选接口已补齐 |
| 用户全部账单 | 桑基图 | ✅ | `/expense/all` 仅返回可访问账本 |
| 分类智能合并 | 实验功能页 | ✅ | 规范化建议与受限合并已补齐 |
| 图表和日历统计 | 数据统计页 | ✅ | 本轮已补日历和上周趋势 |
| AI 角色与特殊规则 | AI 设置、分类规则 | ✅ | 本轮已补 3 个 `/ai-config` 接口 |
| AI 消费结构解读 | 数据统计页 | ✅ | `/ai/judge?activityId={id}` 与 `/ai/engel/{activityId}` 共用同一流式实现 |
| 行程卡片 | 面板 Tab | ✅ | 本轮已补 5 个 `/travel/*` 接口 |
| 行程图片识别 | 面板上传车票/截图 | ✅ | 本轮已补 `/ai/parse`，真实票据识别待验收 |
| 物品库 | 清单-物品库 | ✅ | 本轮已补 4 个 `/checklist/item/*` 接口 |
| 清单模板 | 清单-模板库 | ✅ | 5 个 `/checklist/template/*` 接口 |
| 清单与装箱 | 面板、清单详情 | ✅ | 清单增量更新、装箱、current、删除和实例化已补齐 |
| 图片上传 | 头像、物品图片、账号 | ✅ | `/qiniu/upload-token` 与七牛直传 |
| 数据备份/恢复 | 个人中心 | ✅ | 现有账本和账单接口 |

## 1. 账号、会话与设备

### 1.1 手机号登录：已有

前端：

- `lib/pages/login/logic.dart`
- `lib/pages/login/sms_code/logic.dart`

接口：

| 方法 | 路径 | 状态 |
| --- | --- | --- |
| POST | `/user/login/smsCode?telephone={phone}` | ✅ |
| POST | `/user/login?telephone={phone}&code={code}` | ✅ |

当前不处理。

### 1.2 邮箱验证码登录：待决策

前端登录页可以主动切换到邮箱模式，但服务端只支持手机号。

接口：

| 方法 | 路径 | 状态 |
| --- | --- | --- |
| POST | `/user/login/emailCode?email={email}` | ❌ |

在实现前需要先确认产品是否保留邮箱登录。若保留，应同时补齐邮箱验证码发送、校验、用户查找/自动注册
和防刷机制；若不保留，应移除前端切换入口。

### 1.3 推送设备注册：待实现

触发位置：

- TPNS 注册成功后调用 `/user/device?deviceId={token}`。

接口：

| 方法 | 路径 | 状态 |
| --- | --- | --- |
| POST | `/user/device?deviceId={token}` | ❌ |

建议数据表：

```sql
user_device(
  id,
  user_id,
  platform,
  device_token,
  app_version,
  last_seen_at,
  create_time,
  update_time
)
```

验收点：

- 同一 token 重复注册幂等。
- token 换绑到其他用户时行为明确。
- 注销或推送失效时能解绑。
- 请求显式携带当前鉴权用户，不能只凭 token 更新任意记录。

## 2. 账本与用户

### 2.1 账本列表与切换：已有

接口：

| 方法 | 路径 | 状态 |
| --- | --- | --- |
| GET | `/user/profile/me` | ✅ |
| GET | `/activity/list` | ✅ |
| GET | `/activity/list/joined` | ✅ |
| GET | `/activity/list/all` | ✅ 本轮补齐 |
| GET | `/activity/current` | ✅ |
| PUT | `/activity/current/{activityId}` | ✅ 创建者或成员切换当前账本 |
| GET | `/activity/search/{activityId}` | ✅ |
| POST | `/activity` | ✅ |
| PATCH | `/activity` | ✅ |
| DELETE | `/activity/{activityId}` | ✅ |
| POST | `/activity/join/{activityId}` | ✅ |
| POST | `/activity/exit/{activityId}` | ✅ |
| PATCH | `/user` | ✅ |

验收重点：

- `/activity/list/all` 不漏掉已加入账本。
- 同一个账本不重复。
- 账本详情只向创建者或成员返回。
- 成员通过 `/activity/current/{activityId}` 切换当前账本，不改创建者的账本配置。
- 同一创建者的账本名称去首尾空格后必须唯一；编辑时排除当前账本自身。

## 3. 记账与账单

下一模块的完整技术方案见
[`expense-taxonomy-design.md`](./expense-taxonomy-design.md)。

### 3.1 手工记账、编辑、删除：已有

| 方法 | 路径 | 状态 |
| --- | --- | --- |
| POST | `/expense` | ✅ |
| POST | `/expense/current` | ✅ |
| PATCH | `/expense` | ✅ |
| DELETE | `/expense/{expenseId}/{activityId}` | ✅ |
| GET | `/expense/list/{activityId}` | ✅ |

### 3.2 账单搜索：已有

前端请求：

```text
GET /expense/list/{activityId}?pageNum=1&keyword=午餐
```

服务端已接收 `keyword`，翻页继续携带关键字。

当前实现：

- Controller 接收 `keyword`。
- MyBatis 查询支持 `label/type/userNickname` 等明确字段的模糊搜索。
- 搜索时保持归属校验和分页稳定性。
- 明确空关键字与仅空格的行为。

### 3.3 自定义分类：已有

前端入口：

- `lib/pages/expense_category/controller.dart`

| 方法 | 路径 | 状态 |
| --- | --- | --- |
| GET | `/expense/custom/type/list` | ✅ 本轮补齐 |
| POST | `/expense/custom/type` | ✅ 本轮补齐 |
| DELETE | `/expense/custom/type?id={id}` | ✅ 本轮补齐 |

建议数据表：

```sql
expense_custom_type(
  id,
  user_id,
  type_name,
  type,
  create_time,
  update_time
)
```

需要定义：

- 同名分类是否允许。
- 删除分类是否保留历史账单。
- `expense` 和 `income` 是否分别唯一。

建议先实现“只删除分类配置，历史账单类型不变”。

### 3.4 按分类或日期读取账单：已有

前端入口：

- 图表分类详情。
- 小票打印按日读取。

| 方法 | 路径 | 状态 |
| --- | --- | --- |
| GET | `/expense/list/{activityId}/type?type={name}` | ✅ 本轮补齐 |
| GET | `/expense/list/{activityId}/date?date=yyyy-MM-dd` | ✅ 本轮补齐 |

两个接口都要复用账本归属校验，并定义分页或数据量上限。

### 3.5 全部账单与分类合并：已有

| 方法 | 路径 | 用途 | 状态 |
| --- | --- | --- | --- |
| GET | `/expense/all` | 桑基图数据 | ✅ 本轮补齐 |
| GET | `/expense/merge/suggest` | 规范化分类建议 | ✅ 本轮补齐 |
| POST | `/expense/merge` | 合并可访问账本分类 | ✅ 本轮补齐 |

风险：

- `/expense/all` 不能无界返回全部历史数据。
- `/expense/merge` 只能更新当前用户可访问账本中的账单。
- 不应根据用户提交的任意 `sourceTypes` 跨用户批量更新。

## 4. 图表与统计

### 4.1 当前图表：已有

| 方法 | 路径 | 状态 |
| --- | --- | --- |
| GET | `/charts/weekly/{activityId}` | ✅ |
| GET | `/charts/weekly/type/{activityId}` | ✅ |
| GET | `/charts/weekly/lastWeek/{activityId}` | ✅ 本轮补齐 |
| GET | `/charts/calendar/{activityId}?month=yyyy-MM` | ✅ 本轮补齐 |
| GET | `/activity/search/{activityId}` | ✅ |

### 4.2 AI 消费结构解读：待统一契约

- Flutter 请求：`GET /ai/judge?activityId={id}`，期望 SSE。
- 服务端已有：`GET /ai/engel/{activityId}`，返回 SSE。

建议二选一：

1. `/ai/judge` 兼容入口已补齐，并复用 `/ai/engel/{activityId}` 的实现。
2. 修改 Flutter 使用 `/ai/engel/{activityId}`。

优先建议后端增加兼容入口，避免修改已发布客户端。

## 5. AI 角色与记账

### 5.1 AI 角色与分类规则：已有

| 方法 | 路径 | 状态 |
| --- | --- | --- |
| GET | `/ai-config/current` | ✅ 本轮补齐 |
| POST | `/ai-config/update` | ✅ 本轮补齐 |
| POST | `/ai-config/update/special-config` | ✅ 本轮补齐 |

当前存储策略：

- 称呼、开场白、关系、性格复用 `users` 字段。
- 角色代码、自定义名、主题色、特殊规则写入 `system_config`。

### 5.2 AI 结构化记账：已有

| 方法 | 路径 | 状态 |
| --- | --- | --- |
| GET | `/ai/format?sentence={text}&activityId={id}` | ✅ |
| GET | `/ai/praise/advance?sentence={text}&activityId={id}` | ✅ |
| GET | `/ai/tts?sentence={text}&activityId={id}` | ✅ |

### 5.3 AI 兜底聊天与自动分类：已有

AI 对话兜底模块方案见 [`ai-chat-design.md`](./ai-chat-design.md)。

| 方法 | 路径 | 用途 | 状态 |
| --- | --- | --- | --- |
| GET | `/ai/chat?sentence={text}&activityId={id}` | 结构化记账失败后的纯聊天 | ✅ |
| GET | `/ai/type?sentence={text}` | 根据备注推断账单分类 | ✅ |

实现边界：

- `/ai/chat` 只回答，不写账单。
- `/ai/type` 返回前端可直接选中的分类，同时兼容内置分类和用户自定义分类；模型输出不在候选列表时回退“其他”。
- 两者都要限制频次并记录调用成本。

## 6. 行程

### 6.1 行程卡片：已有

详细技术方案见 [`travel-crud-design.md`](./travel-crud-design.md)。

前端入口：

- `lib/pages/mission_dashboard/controller.dart`
- `lib/pages/mission_dashboard/view.dart`
- `lib/pages/mission_dashboard/widget/trip_*.dart`

| 方法 | 路径 | 用途 | 状态 |
| --- | --- | --- | --- |
| GET | `/travel/list` | 冷启动加载行程 | ✅ 本轮补齐 |
| POST | `/travel/save` | 手动新增 | ✅ 本轮补齐 |
| PUT | `/travel/edit` | 编辑 | ✅ 本轮补齐 |
| POST | `/travel/reorder` | 横向拖拽排序 | ✅ 本轮补齐 |
| DELETE | `/travel/delete/{id}` | 删除 | ✅ 本轮补齐 |

本批已经实现这一组，原因是：

- 功能独立。
- 不需要依赖清单模板。
- 可以单独消除面板的一半启动 404。
- CRUD 和排序逻辑清晰。

已落库的数据表：

```sql
travel(
  id,
  user_id,
  type,
  status,
  number,
  duration,
  dep_city,
  dep_station,
  dep_time,
  dep_date,
  dep_gate,
  arr_city,
  arr_station,
  arr_time,
  day_diff,
  seat_class,
  seat_detail,
  remark,
  index_order,
  create_time,
  update_time,
  deleted_at
)
```

当前实现说明：

- 表结构、独立迁移和建库脚本见
  [`schema.sql`](./schema.sql)、
  [`migrations/20261212_travel.sql`](./migrations/20261212_travel.sql)。
- 创建、编辑、删除、查询均按 JWT `userId` 限定，删除使用软删除。
- 重排按数组顺序生成 `0..n-1`，请求 ID 集必须与当前用户完整有效 ID 集一致。
- Flutter 已等待接口结果、回填新增 ID，并对编辑/删除/排序失败回滚。

验收点：

- 行程列表只返回当前用户数据。
- 新增后返回 `id`，前端无需刷新才能编辑。
- 重排接口只更新当前用户 ID 对应的行程。
- 删除不存在的 ID 行为明确。

### 6.2 车票/行程截图识别：已有

详细技术方案见 [`travel-image-parse-design.md`](./travel-image-parse-design.md)。

| 方法 | 路径 | 状态 |
| --- | --- | --- |
| POST | `/ai/parse` multipart `file` | ✅ 本轮补齐 |

接口输出可直接转换为 `TripModel`，用户确认后复用 `/travel/save`。图片只在内存中
处理，不保存到磁盘或对象存储。

## 7. 背包清单

面板冷启动还会调用：

- `GET /checklist/trip/detail/current`
- `GET /travel/list`

因此清单功能拆分时，应保证“当前清单不存在”返回成功和默认空结构，而不是 404。

### 7.1 物品库：已有

阶段详细方案见 [`checklist-foundation-design.md`](./checklist-foundation-design.md)。

前端入口：

- `lib/pages/mission_dashboard/pages/item_library/`

| 方法 | 路径 | 状态 |
| --- | --- | --- |
| GET | `/checklist/item/list/all` | ✅ 本轮补齐 |
| POST | `/checklist/item/add` | ✅ 本轮补齐 |
| POST | `/checklist/item/update` | ✅ 本轮补齐 |
| POST | `/checklist/item/delete/{id}` | ✅ 本轮补齐 |

已落库数据表：

```sql
checklist_item_library(
  id,
  user_id,
  name,
  category,
  icon,
  img,
  create_time,
  update_time,
  deleted_at
)
```

物品新增、更新、删除均按 JWT 用户隔离，删除使用软删除。新增返回数据库真实 ID
和 `createTime`。

### 7.2 清单模板：已有

剩余背包清单能力的完整方案见
[`checklist-complete-design.md`](./checklist-complete-design.md)。

前端入口：

- `lib/pages/mission_dashboard/pages/item_template/`

| 方法 | 路径 | 状态 |
| --- | --- | --- |
| GET | `/checklist/template/list` | ✅ 本轮补齐 |
| POST | `/checklist/template/create` | ✅ 本轮补齐 |
| POST | `/checklist/template/update` | ✅ 本轮补齐 |
| POST | `/checklist/template/delete/{id}` | ✅ 本轮补齐 |
| POST | `/checklist/template/copy/{id}` | ✅ 本轮补齐 |

已落库数据表：

- `checklist_template`
- `checklist_template_item`

模板更新包含完整 `itemList`，需要采用事务覆盖明细，并校验所有物品属于当前用户或属于允许共享的系统物品。

### 7.3 清单与装箱：已有

前端入口：

- `lib/pages/mission_dashboard/controller.dart`
- `lib/pages/mission_dashboard/pages/trip_checklist/`

| 方法 | 路径 | 状态 |
| --- | --- | --- |
| GET | `/checklist/trip/list` | ✅ 本轮补齐 |
| GET | `/checklist/trip/detail/current` | ✅ 本轮补齐 |
| GET | `/checklist/trip/detail/{tripId}` | ✅ 本轮补齐 |
| POST | `/checklist/trip/create` | ✅ 本轮补齐 |
| POST | `/checklist/trip/update` | ✅ 本轮补齐 |
| POST | `/checklist/trip/delete/{id}` | ✅ 本轮补齐 |
| POST | `/checklist/trip/instantiate` | ✅ 本轮补齐 |
| POST | `/checklist/trip/toggle?tripItemId={id}&isPacked={bool}` | ✅ 本轮补齐 |
| PUT | `/checklist/trip/toggle/{id}` | ✅ 本轮补齐 |

数据表：

- `checklist_trip`
- `checklist_trip_item`

约束：

- 每个用户最多一个 `is_current=true` 的清单。
- 本条已实现：第一条清单在同事务中锁定 `users` 行后自动设为 current。
- 切换当前清单时在同一事务中清理旧当前清单。
- 模板实例化需要复制模板明细快照，后续模板变化不能反向影响已创建清单。
- 两条 toggle 路由复用同一 Service，避免状态语义分叉。

## 8. 功能批次建议

按“一个功能完整交付”而非“一层代码一次交付”：

| 批次 | 功能 | 接口数 | 依赖 |
| --- | --- | ---: | --- |
| A | 行程 CRUD 与排序 | 5 | 新建 `travel` |
| B | 清单读模型与启动空态 | 3 | 新建 `checklist_trip/trip_item` |
| C | 物品库 | 4 | 新建 `checklist_item_library` |
| D | 清单模板 | 5 | 物品库 |
| E | 清单创建、切换、装箱、模板实例化 | 6 | B + D |
| F | 行程图片识别 | 1 | A |
| G | AI 兜底聊天与自动分类 | 2 | AI Provider |
| H | 账单搜索契约 | 1 | 现有 `expense` |
| I | 自定义分类 | 3 | 新建分类表 |
| J | 分类/日期/全部账单 | 3 | 现有 `expense` |
| K | 分类智能合并 | 2 | J + 自定义分类 |
| L | 推送设备注册 | 1 | 新建设备表 |
| M | 邮箱登录决策与实现 | 1 | 产品确认 |

每个批次完成后必须单独形成可验收闭环，不把所有表和服务一次性堆在一起。

## 9. 每个功能批次的交付清单

1. 数据表与幂等迁移 SQL。
2. 前端需要的响应 DTO 和字段名确认。
3. Mapper 与 Service。
4. Controller 路由、JWT 鉴权和资源归属校验。
5. 参数校验、空数据、重复数据和越权测试。
6. Flutter 实际请求联调。
7. App 启动或页面切换时 Network 无 404。
8. 文档更新接口状态。

## 10. 当前优先决策

行程 CRUD、图片识别、背包清单完整能力、账单分类/检索/汇总和 AI 对话兜底已完成。
后续可进入推送设备、邮箱登录或其他产品功能批次，并补 Flutter 真机验收。
