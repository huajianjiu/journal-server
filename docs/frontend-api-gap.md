# Flutter 前端缺失接口盘查

盘查日期：2026-12-12

按用户功能拆分、可直接用于后续分批实施的功能路线见
[`api-feature-roadmap.md`](./api-feature-roadmap.md)。

## 1. 范围与结论

本次盘查覆盖：

- Flutter：`journal-flutter/lib/**/*.dart` 中所有 `HttpRequest.request`、`BackupApi` 和直接 Dio 调用。
- 服务端：`journal-server/src/main/java/com/uuorb/journal/controller/**/*.java` 中实际注册的 Spring MVC 路由。
- 数据层：`journal-server/docs/schema.sql` 中现有表结构。

Flutter 当前约有 86 处 HTTP 调用点（含重复调用和已禁用的登录入口），路径都相对于服务端
`http://<host>:5666/api`。本文接口路径省略公共前缀 `/api`，响应默认使用：

```json
{
  "code": 0,
  "msg": "success",
  "data": {}
}
```

本轮已经补齐以下前端已经在调用、但原先返回 404 的接口：

| 方法 | 接口 | 用途 |
| --- | --- | --- |
| GET | `/activity/list/all` | 聚合自己创建和已加入的账本 |
| PUT | `/activity/current/{activityId}` | 创建者或成员切换当前账本 |
| GET | `/charts/calendar/{activityId}?month=yyyy-MM` | 月度日历收支统计 |
| GET | `/charts/weekly/lastWeek/{activityId}` | 上周趋势 |
| GET | `/ai-config/current` | 获取 AI 角色配置 |
| POST | `/ai-config/update` | 保存 AI 角色配置 |
| POST | `/ai-config/update/special-config` | 保存分类特殊规则 |
| POST | `/ai/parse` | 识别车票/机票/行程截图并返回行程草稿 |
| GET/POST/DELETE | `/expense/custom/type*` | 自定义账单分类 |
| GET | `/expense/list/{activityId}/type|date` | 按分类/日期筛选账单 |
| GET | `/expense/all` | 当前用户可访问账本的全部账单 |
| GET/POST | `/expense/merge*` | 分类合并建议与执行 |
| GET | `/ai/asr/session` | 为聊天实时语音签发短期 Qwen ASR Token |

当前仍缺 **3 个唯一路由**：

- 行程接口：0 个（5 个 `/travel/*` 已于 2026-12-12 补齐）。
- 背包清单接口：0 个（清单壳、物品库、模板和装箱接口均已补齐）。
- AI 接口：0 个（`/ai/parse`、`/ai/type`、`/ai/chat` 和 `/ai/judge` 均已补齐）。
- 账单扩展接口：0 个（分类、检索、筛选、汇总和合并已补齐）。
- 邮箱验证码登录：1 个。
- 推送设备接口：1 个。
- 已停用 Apple 登录：1 个。

## 2. 服务端当前数据表

`docs/schema.sql` 目前包含：

- `users`
- `activity`
- `activity_user_rel`
- `expense`
- `user_log`
- `system_config`
- `travel`
- `checklist_trip`
- `checklist_item_library`
- `checklist_trip_item`
- `checklist_template`
- `checklist_template_item`
- `expense_custom_type`

推送设备仍没有表结构和对应 Mapper。
这些功能不能只补 Controller；需要同时补表、Mapper、Service、归属校验、接口测试和迁移脚本。

## 3. P0：行程与背包清单

“面板”目前是默认 Tab，`MissionController.onInit()` 会立即调用
`/checklist/trip/detail/current` 和 `/travel/list`。清单壳和当前清单空态已补齐，
预计冷启动不再出现对应 404。

前端入口：

- `journal-flutter/lib/pages/tabbar_layout/controller.dart`
- `journal-flutter/lib/pages/mission_dashboard/controller.dart`
- `journal-flutter/lib/pages/mission_dashboard/pages/trip_checklist/controller.dart`
- `journal-flutter/lib/pages/mission_dashboard/pages/item_library/controller.dart`
- `journal-flutter/lib/pages/mission_dashboard/pages/item_template/controller.dart`

### 3.1 行程

前端模型：`journal-flutter/lib/models/trip_card_model.dart`

| 方法 | 缺失接口 | 请求参数 | 客户端期望 |
| --- | --- | --- | --- |
| GET | `/travel/list` | 无 | 已补齐；`data` 为行程数组 |
| POST | `/travel/save` | `TripModel.toJson()` | 已补齐；返回带数据库 `id` 的对象 |
| PUT | `/travel/edit` | `TripModel.toJson()` | 已补齐；按 `id` 更新 |
| POST | `/travel/reorder` | `TripModel[]` | 已补齐；保存完整拖拽顺序 |
| DELETE | `/travel/delete/{id}` | 路径 `id` | 已补齐；软删除当前用户行程 |

客户端字段：

- `id`
- `type`
- `status`
- `transport.number`
- `transport.duration`
- `departure.city`
- `departure.station_airport`
- `departure.time`
- `departure.date`
- `departure.gate_platform`
- `arrival.city`
- `arrival.station_airport`
- `arrival.time`
- `arrival.day_diff`
- `finance.seat_class`
- `finance.seat_detail`
- `meta.remark`
- `index_order`

已新增 `travel` 表，包含 `id/user_id/type/status/.../index_order/create_time/update_time/deleted_at`。
所有查询和修改必须按 JWT 中的 `userId` 限制归属，不能仅凭前端传入的 `id` 操作。

### 3.2 背包清单

前端模型：

- `journal-flutter/lib/models/trip.dart`
- `journal-flutter/lib/models/trip_item.dart`
- `journal-flutter/lib/models/item_library_model.dart`
- `journal-flutter/lib/models/checklist_template_model.dart`

#### 清单行程与物品

| 方法 | 接口 | 请求参数 | 用途 |
| --- | --- | --- | --- |
| GET | `/checklist/trip/list` | 无 | 已补齐；获取用户的清单列表 |
| GET | `/checklist/trip/detail/current` | 无 | 已补齐；无当前清单时返回 `data:null` |
| GET | `/checklist/trip/detail/{tripId}` | 路径 `tripId` | 已补齐；切换清单详情 |
| POST | `/checklist/trip/create` | `{"name": string}` | 已补齐；新建清单 |
| POST | `/checklist/trip/update` | `Trip`，含 `itemList` | 已补齐；增量更新清单及物品 |
| POST | `/checklist/trip/delete/{id}` | 路径 `id` | 已补齐；删清单及物品 |
| POST | `/checklist/trip/instantiate` | `sourceTemplateId/name` | 已补齐；服务端快照实例化 |
| POST | `/checklist/trip/toggle?tripItemId={id}&isPacked={bool}` | query | 已补齐；单项装箱 |
| PUT | `/checklist/trip/toggle/{id}` | 路径 `id` | 已补齐；切换当前清单 |

#### 物品库

| 方法 | 缺失接口 | 请求参数 | 用途 |
| --- | --- | --- | --- |
| GET | `/checklist/item/list/all` | 无 | 已补齐；获取用户物品库 |
| POST | `/checklist/item/add` | `name/category/img` | 已补齐；新增物品 |
| POST | `/checklist/item/update` | `id/name/category/img/createTime` | 已补齐；更新物品 |
| POST | `/checklist/item/delete/{id}` | 路径 `id` | 已补齐；软删除物品 |

#### 物品模板

| 方法 | 缺失接口 | 请求参数 | 用途 |
| --- | --- | --- | --- |
| GET | `/checklist/template/list` | 无 | 已补齐；获取模板列表 |
| POST | `/checklist/template/create` | `name/description/category` | 已补齐；创建模板 |
| POST | `/checklist/template/update` | 完整 `ChecklistTemplate`，含 `itemList` | 已补齐；更新模板及物品 |
| POST | `/checklist/template/delete/{id}` | 路径 `id` | 已补齐；删除模板 |
| POST | `/checklist/template/copy/{id}` | `{"newTemplateName": string}` | 已补齐；复制模板 |

建议表：

- `checklist_trip(id,user_id,name,is_current,create_time,update_time)`
- `checklist_trip_item(id,trip_id,item_name,quantity,is_packed,index_order)`
- `checklist_item_library(id,user_id,name,category,img,create_time,update_time)`
- `checklist_template(id,user_id,name,description,category,create_time,update_time)`
- `checklist_template_item(id,template_id,item_id,item_name,quantity,index_order)`

注意当前前端有两套装箱状态接口：

- 主面板：`POST /checklist/trip/toggle?...`
- 清单页：`PUT /checklist/trip/toggle/{id}`

服务端可以保留两个兼容路由，但应落到同一套 Service 逻辑。

## 4. P0：AI 对话与行程识别

前端入口：

- `journal-flutter/lib/pages/chat/controller.dart`
- `journal-flutter/lib/pages/expense/controller.dart`
- `journal-flutter/lib/pages/charts/controller.dart`
- `journal-flutter/lib/pages/mission_dashboard/controller.dart`

| 方法 | 接口 | 请求参数 | 用途与替代方案 |
| --- | --- | --- | --- |
| GET | `/ai/chat` | `sentence/activityId` | 已补齐；`/ai/format` 业务失败后的无状态聊天，校验账本权限并应用 `AIConfig` |
| GET | `/ai/type` | `sentence` | 已补齐；只返回内置或当前用户自定义分类 |
| GET | `/ai/judge` | `activityId`，SSE 流 | 已补齐，与 `/ai/engel/{activityId}` 共用流式实现 |
| POST | `/ai/parse` | `multipart/form-data: file` | 已补齐；识别车票/行程截图，返回 `TripModel` 草稿 |

实现要求：

- `/ai/chat` 不能直接复用会写账单的 `/ai/format`，否则纯聊天也会误记账。
- `/ai/parse` 已限制上传大小与格式，图片只在内存中处理，不写入公开目录。
- 所有带 `activityId` 的 AI 请求都应执行与账单接口一致的账本归属校验。
- `/ai/judge` 与 `/ai/engel` 需要确认最终保留哪一个契约，避免两套重复逻辑。

## 5. P1：账单扩展能力

前端入口：

- `journal-flutter/lib/pages/expense_category/controller.dart`
- `journal-flutter/lib/pages/current_activity/expense_page_source.dart`
- `journal-flutter/lib/pages/charts/controller.dart`
- `journal-flutter/lib/pages/lab/controller.dart`
- `journal-flutter/lib/pages/lab/smart_merge/view.dart`

### 5.1 自定义分类

| 方法 | 缺失接口 | 请求参数 | 用途 |
| --- | --- | --- | --- |
| GET | `/expense/custom/type/list` | 无 | 已补齐；获取用户自定义分类 |
| POST | `/expense/custom/type` | `typeName/type` | 已补齐；新增分类 |
| DELETE | `/expense/custom/type?id={id}` | query `id` | 已补齐；软删除分类 |

预期分类对象：

```json
{
  "id": 1,
  "typeName": "宠物",
  "type": "expense"
}
```

建议新增 `expense_custom_type(id,user_id,type_name,type,create_time,update_time)`。
删除分类前需要定义已有账单的处理规则，建议只删除分类配置，不改历史账单的 `expense.type`。

### 5.2 账单筛选与图表

| 方法 | 缺失接口 | 请求参数 | 用途 |
| --- | --- | --- | --- |
| GET | `/expense/list/{activityId}/type?type={name}` | 分类 | 已补齐；图表按分类加载 |
| GET | `/expense/list/{activityId}/date?date=yyyy-MM-dd` | 日期 | 已补齐；小票按天读取 |
| GET | `/expense/all` | 无 | 已补齐；桑基图加载可见账单 |

`GET /expense/list/{activityId}?pageNum=1&keyword=xxx` 已补齐 keyword 参数，
支持备注、分类和金额文本筛选，翻页继续携带关键字。

### 5.3 智能合并分类

| 方法 | 缺失接口 | 请求参数 | 用途 |
| --- | --- | --- | --- |
| GET | `/expense/merge/suggest` | 无 | 已补齐；返回规范化合并建议 |
| POST | `/expense/merge` | `targetType/sourceTypes[]` | 已补齐；仅合并可访问账本 |

前端期望建议对象可映射为 `MergeSuggestion.fromJson`。合并操作必须限定当前用户可访问的账本，
不能按全局 `type` 直接批量更新所有人的数据。

## 6. P1：邮箱验证码登录

登录页允许在手机号和邮箱模式之间切换：

- `journal-flutter/lib/pages/login/logic.dart`
- `journal-flutter/lib/pages/login/sms_code/logic.dart`

| 方法 | 缺失接口 | 请求参数 | 状态 |
| --- | --- | --- | --- |
| POST | `/user/login/emailCode?email={email}` | 邮箱 | 前端可主动切换到邮箱模式，当前请求会 404 |

需要决定是补齐邮箱发送验证码与邮箱登录，还是从登录页移除邮箱模式。

## 7. P1：推送设备注册

| 方法 | 缺失接口 | 请求参数 | 调用位置 |
| --- | --- | --- | --- |
| POST | `/user/device?deviceId={token}` | query `deviceId` | `journal-flutter/lib/pages/tabbar_layout/controller.dart` |

当前服务端没有设备注册表或 Mapper。建议新增：

`user_device(id,user_id,platform,device_token,app_version,last_seen_at,create_time,update_time)`

同一设备 token 应幂等更新，并考虑设备换绑、注销时解绑以及推送失败后的失效清理。

## 8. P2：已停用登录接口

| 方法 | 缺失接口 | 状态 |
| --- | --- | --- |
| POST | `/user/login/apple?code={code}` | Flutter 受 `kAppleLoginEnabled=false` 控制，当前不应恢复 |

Apple 登录不建议在本轮业务能力补齐中优先实现。

## 9. 建议实施顺序

1. **启动 404 清零**：行程 5 个接口 + 清单读接口 + 清单 CRUD。
2. **面板可用闭环**：物品库、模板、模板实例化、装箱状态、行程 AI 图片识别。
3. **记账核心闭环**：已完成 `/ai/chat`、`/ai/type` 和账单关键字过滤。
4. **账单扩展**：自定义分类、按类型/日期查询、全部账单、智能合并。
5. **辅助能力**：邮箱登录决策、推送设备注册、小票与桑基图接口。
6. **兼容清理**：处理 `/ai/judge` 与 `/ai/engel` 的重复契约，删除或明确保留遗留登录接口。

## 10. 验收建议

每批接口落地时至少覆盖：

- Controller 路由和统一 `Result` 响应。
- JWT 鉴权与资源归属校验。
- 空数据、非法参数、重复创建、跨用户访问。
- 分页和排序稳定性。
- Flutter 端实际请求路径、方法、字段名一致。
- App 冷启动和面板切页时 Network 中不再出现对应 404。
