# 行程 CRUD 与排序技术方案

状态：已实施（后端 CRUD/排序 + Flutter 交互修复；自动化与本地真实 MySQL/JWT smoke test 已通过）

目标功能：面板 Tab 中的“当前行程”卡片列表，包括手动新增、编辑、删除和横向拖拽排序。

## 1. 目标与边界

本批次只实现：

- 查询当前用户的行程列表。
- 新增行程。
- 编辑本人行程。
- 删除本人行程。
- 保存行程列表顺序。

本批次不实现：

- 车票/行程截图 AI 识别。
- 行程提醒、日历同步、12306/携程订单同步。
- 多人共享行程。
- 历史行程归档。
- 实时航班/车次状态。

对应 Flutter 功能：

- `lib/pages/mission_dashboard/controller.dart`
- `lib/pages/mission_dashboard/widget/trip_list_view.dart`
- `lib/pages/mission_dashboard/widget/trip_edit_dialog.dart`
- `lib/pages/mission_dashboard/widget/trip_card_item.dart`
- `lib/models/trip_card_model.dart`

对应接口：

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/travel/list` | 获取当前用户全部行程 |
| POST | `/travel/save` | 新增行程 |
| PUT | `/travel/edit` | 编辑行程 |
| POST | `/travel/reorder` | 保存完整行程顺序 |
| DELETE | `/travel/delete/{id}` | 删除行程 |

所有路径省略公共前缀 `/api`，所有接口都要求有效的 `Authorization` JWT。

## 2. 前端当前行为

### 2.1 加载

`MissionController.loadTrips()`：

```text
GET /travel/list
-> response.data 作为数组
-> TripModel.fromJson()
-> 显示横向 ReorderableListView
```

因此 `data` 必须是行程对象数组，不能直接返回 MyBatis 分页对象。

### 2.2 新增

当前流程：

```text
TripEditDialog
-> 构造 TripModel
-> trips.add(newTrip)
-> POST /travel/save
```

现有问题：

- 不等待后端结果。
- 不把服务端生成的 `id` 回填到本地对象。
- 新建卡片在刷新前可能是 `id=null`。
- 此时编辑会发送 `id=null`，删除会请求 `/travel/delete/null`。
- 即使 API 失败，界面仍立即显示“行程已添加”。

本功能必须同时修正前端保存流程，否则后端即使正确返回新 `id`，页面上的新增行程仍无法立即编辑或删除。

### 2.3 编辑

当前流程：

```text
PUT /travel/edit
body = TripModel 当前完整字段
```

客户端先替换本地卡片，再发请求。服务端应将 `PUT` 定义为完整替换，并返回更新后的对象。

### 2.4 删除

当前流程：

```text
DELETE /travel/delete/{trip.id}
```

客户端先移除卡片，不检查响应。服务端必须用 JWT 用户限制删除范围。

### 2.5 排序

当前流程：

```text
POST /travel/reorder
body = TripModel[]
```

客户端没有更新每个对象的 `index_order`，所以服务端不能依赖请求体中的 `index_order`，
必须按数组元素顺序重新生成 `0..n-1`。

## 3. 核心设计决策

| 决策 | 方案 |
| --- | --- |
| 用户归属 | 只使用 JWT `@UserId`，忽略客户端传入的用户字段 |
| 数据范围 | 行程属于用户，不挂在账本 `activityId` 下 |
| 更新语义 | `PUT /travel/edit` 按完整对象替换 |
| 新增顺序 | 默认追加到列表末尾 |
| 排序顺序 | 服务端根据完整数组位置重算 |
| 排序原子性 | 整个重排在一个事务内完成 |
| 删除策略 | 软删除，写入 `deleted_at`，常规查询自动排除 |
| 返回结构 | 保持 Flutter `TripModel.fromJson` 期望的嵌套 JSON |
| 数据量 | 按当前横向卡片 UI 一次返回，不做无需求依据的容量限制 |
| 并发策略 | 最后写入生效；本批次不加入乐观锁 |

## 4. 数据表设计

新增表 `travel`：

```sql
CREATE TABLE IF NOT EXISTS `travel`
(
    `id`           INT AUTO_INCREMENT PRIMARY KEY,
    `user_id`      VARCHAR(64)  NOT NULL COMMENT '所属用户',
    `type`         VARCHAR(16)  NOT NULL COMMENT 'Train / Flight',
    `status`       VARCHAR(32)  NOT NULL DEFAULT 'Pending',
    `transport_number`
                   VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '车次/航班号',
    `transport_duration`
                   VARCHAR(32)  NOT NULL DEFAULT '' COMMENT '展示时长',
    `dep_city`     VARCHAR(64)  NOT NULL DEFAULT '',
    `dep_station`  VARCHAR(128)          DEFAULT NULL,
    `dep_time`     TIME         NOT NULL,
    `dep_date`     DATE         NOT NULL,
    `dep_gate`     VARCHAR(64)           DEFAULT NULL,
    `arr_city`     VARCHAR(64)  NOT NULL DEFAULT '',
    `arr_station`  VARCHAR(128)          DEFAULT NULL,
    `arr_time`     TIME         NOT NULL,
    `day_diff`     SMALLINT     NOT NULL DEFAULT 0,
    `seat_class`   VARCHAR(64)           DEFAULT NULL,
    `seat_detail`  VARCHAR(64)           DEFAULT NULL,
    `remark`       VARCHAR(512)          DEFAULT NULL,
    `index_order`  INT          NOT NULL DEFAULT 0,
    `create_time`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP
                                ON UPDATE CURRENT_TIMESTAMP,
    `deleted_at`   DATETIME              DEFAULT NULL,
    KEY `idx_travel_user_order` (`user_id`, `deleted_at`, `index_order`, `id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='用户行程';
```

设计说明：

- 日期和时间保存为 MySQL `DATE/TIME`，接口仍输出 `yyyy-MM-dd` 和 `HH:mm` 字符串。
- `dep_time/arr_time` 表示出发地和目的地的当地时间，不保存 UTC。
- `day_diff` 表示到达日期相对出发日期跨了几天。
- `index_order` 不设唯一索引，避免重排过程中的临时冲突；同值时用 `id` 稳定排序。
- `deleted_at` 为空表示有效行程；删除时只写时间，不物理清除数据。
- 删除后不立即重排剩余记录，允许 `index_order` 留空；查询使用 `id` 作为同值时的稳定排序。
- 仓库需要同时更新 `docs/schema.sql`，并增加单独的可执行迁移脚本。

## 5. API 契约

### 5.1 统一行程 JSON

```json
{
  "id": 12,
  "type": "Train",
  "status": "Pending",
  "index_order": 0,
  "transport": {
    "number": "G1234",
    "duration": "2小时18分"
  },
  "departure": {
    "city": "上海",
    "station_airport": "虹桥站",
    "time": "08:15",
    "date": "2026-12-20",
    "gate_platform": "8A"
  },
  "arrival": {
    "city": "北京",
    "station_airport": "北京南站",
    "time": "10:33",
    "day_diff": 0
  },
  "finance": {
    "seat_class": "二等座",
    "seat_detail": "12车05A"
  },
  "meta": {
    "remark": "带身份证"
  }
}
```

JSON 字段必须保持现有前端命名，包括：

- 顶层 `index_order`。
- `transport`、`departure`、`arrival`、`finance`、`meta` 嵌套对象。
- 嵌套字段使用 `station_airport`、`gate_platform`、`day_diff`、`seat_class`、
  `seat_detail`。

### 5.2 查询列表

`GET /travel/list`

响应：

```json
{
  "code": 0,
  "msg": "success",
  "data": []
}
```

规则：

- 只查询 JWT 用户的数据。
- 只查询 `deleted_at IS NULL` 的记录。
- 排序为 `index_order ASC, id ASC`。
- 空列表返回 `data: []`，不能返回 `null`。

### 5.3 新增

`POST /travel/save`

请求体是统一行程 JSON，可省略 `id` 和 `index_order`。

服务端处理：

1. 从 JWT 获取 `userId`。
2. 校验字段。
3. 查询当前用户最大 `index_order`，新增项放到末尾。
4. 插入并回填自增主键。
5. 返回创建后的完整行程对象。

响应：

```json
{
  "code": 0,
  "msg": "success",
  "data": {
    "id": 12,
    "...": "完整行程字段"
  }
}
```

### 5.4 编辑

`PUT /travel/edit`

请求体必须带 `id`，并按完整对象更新。

规则：

- `id` 缺失返回参数错误。
- `id` 不存在或不属于当前用户，统一返回 `NOT_OWN_RESOURCE`。
- 不修改 `user_id`、`create_time`。
- 可选字段传 `null` 或空字符串时允许清空。
- 返回更新后的完整对象。

### 5.5 删除

`DELETE /travel/delete/{id}`

规则：

- 删除 SQL 更新 `deleted_at = NOW()`，并同时限制 `id + user_id + deleted_at IS NULL`。
- 受影响行数为 0 时返回 `NOT_OWN_RESOURCE`。
- 成功返回 `data: null`。
- 后续可直接基于 `deleted_at` 增加恢复能力，不需要单独的历史表。

### 5.6 排序

`POST /travel/reorder`

请求体沿用 Flutter 当前发送的完整数组：

```json
[
  {"id": 12, "...": "其他字段"},
  {"id": 15, "...": "其他字段"}
]
```

服务端处理：

1. 提取数组中的 `id`。
2. 检查 ID 非空、无重复。
3. 查询当前用户全部行程 ID。
4. 请求集合必须与当前用户全部有效行程 ID 完全一致，否则整批拒绝。
5. 按数组位置生成 `index_order = 0..n-1`。
6. 在同一事务中批量更新。
7. 成功返回 `data: null`；客户端已持有按数组顺序排列的本地列表。

请求体里的其他行程字段只用于兼容现有 Flutter 调用，不参与更新。

## 6. Java 分层设计

### 6.1 文件规划

建议新增：

```text
src/main/java/com/uuorb/journal/
  controller/TravelController.java
  controller/vo/TravelVO.java
  mapper/TravelMapper.java
  model/Travel.java
  service/TravelService.java

src/main/resources/mapper/TravelMapper.xml

src/test/java/com/uuorb/journal/
  controller/TravelControllerTest.java
  service/TravelServiceTest.java
```

### 6.2 Controller

```text
TravelController
  GET  /travel/list
  POST /travel/save
  PUT  /travel/edit
  POST /travel/reorder
  DELETE /travel/delete/{id}
```

约定：

- Controller 只负责参数校验入口、调用 Service 和包装 `Result`。
- 每个接口加 `@Authorization`。
- 每个接口通过 `@UserId String userId` 获取用户。
- 不使用 `@Log` 记录完整行程请求体，因为车次、日期、城市和座位属于敏感出行信息。
- 如果后续需要审计，只记录 `userId`、动作、行程 ID 和耗时，不记录正文。

### 6.3 DTO 与数据库实体

使用两个模型：

- `Travel`：扁平数据库实体，对应 `travel` 表。
- `TravelVO`：嵌套 API 对象，严格匹配 Flutter JSON。

`TravelVO` 建议包含内部类型：

- `TransportVO`
- `DepartureVO`
- `ArrivalVO`
- `FinanceVO`
- `MetaVO`

Service 负责两者转换，避免通过 Jackson 注解把数据库列名和外部契约耦合。
这些内部类型可以放在同一个 `TravelVO.java` 中，无需拆成多个小文件。

### 6.4 Mapper

建议方法：

```text
List<Travel> selectByUserId(String userId)
Travel selectByIdAndUserId(Integer id, String userId)
int insert(Travel travel)
int updateByIdAndUserId(Travel travel)
int softDeleteByIdAndUserId(Integer id, String userId)
Integer selectMaxIndexOrder(String userId)
int updateOrder(String userId, List<Travel> items)
```

注意：

- `insert` 使用 `useGeneratedKeys=true` 和 `keyProperty=id`。
- `update/softDelete` 的 Mapper SQL 必须显式包含 `user_id`。
- 常规查询和写操作都必须排除 `deleted_at IS NOT NULL` 的记录。
- `selectMaxIndexOrder` 只计算 `deleted_at IS NULL` 的记录。
- `updateOrder` 只读取 `Travel.id` 和 `Travel.indexOrder`，不会更新其他字段。
- `updateOrder` 必须限制 `user_id`，并排除已删除记录。
- `updateOrder` 使用一次批量 `CASE id WHEN ...` 更新，或事务内逐条更新。
- 列表查询始终按 `index_order ASC, id ASC` 排序。

### 6.5 Service

建议方法：

```text
List<TravelVO> list(String userId)
TravelVO create(String userId, TravelVO request)
TravelVO update(String userId, TravelVO request)
void delete(String userId, Integer id)
void reorder(String userId, List<TravelVO> ordered)
```

关键规则：

- `create` 忽略客户端传入的 `id` 和 `index_order`。
- `update` 和 `delete` 不先按主键查询再交给无条件 SQL，而是把 `user_id` 直接放进写操作条件。
- `reorder` 使用 `@Transactional`。
- `reorder` 的集合校验和写操作处于同一事务。

## 7. 参数校验

### 7.1 字段规则

| 字段 | 规则 |
| --- | --- |
| `type` | 必填，当前允许 `Train`、`Flight` |
| `status` | 默认 `Pending`，最大 32 字符 |
| `transport.number` | 必填，最大 64 字符 |
| `transport.duration` | 可空，最大 32 字符 |
| `departure.city` | 必填，最大 64 字符 |
| `departure.station_airport` | 可空，最大 128 字符 |
| `departure.date` | 必填，`yyyy-MM-dd` |
| `departure.time` | 必填，`HH:mm` |
| `departure.gate_platform` | 可空，最大 64 字符 |
| `arrival.city` | 必填，最大 64 字符 |
| `arrival.station_airport` | 可空，最大 128 字符 |
| `arrival.time` | 必填，`HH:mm` |
| `arrival.day_diff` | 范围 `0..7` |
| `finance.seat_class` | 可空，最大 64 字符 |
| `finance.seat_detail` | 可空，最大 64 字符 |
| `meta.remark` | 可空，最大 512 字符 |

### 7.2 前端同步改动

本功能不能只改后端，Flutter 端需要同批处理：

1. 保存前校验必填项和日期时间格式。
2. `POST /travel/save` 改为 `await`。
3. 成功后用响应 `data` 替换本地临时对象，回填服务端 `id/index_order`。
4. 编辑、删除、排序等待接口响应；失败时回滚本地列表并提示。
5. 重排请求显式发送 `trips.map((e) => e.toJson()).toList()`。
6. `TripModel.fromJson` 对嵌套对象做防御性解析，避免异常响应导致页面崩溃。

## 8. 错误处理

建议返回：

| 场景 | `code` | 文案方向 |
| --- | ---: | --- |
| 缺少 `id` | 401 | 参数错误 |
| 日期/时间格式错误 | 401 | 参数错误 |
| 行程不存在或不属于当前用户 | 405 | 无资源访问权限，或不存在 |
| 排序 ID 重复/缺失/越权 | 401 | 排序列表与当前数据不一致，请刷新后重试 |
| 数据库异常 | 500 | 系统错误 |

排序出现集合不一致时，应整批拒绝，禁止部分更新。

## 9. 鉴权与安全

- 所有 SQL 都必须以 JWT 中的 `userId` 为范围。
- 不接收客户端 `user_id`。
- 不信任请求体中的 `index_order`。
- 不通过“先查是否属于用户、再按 id 更新”两段式流程完成写操作，避免校验与写入之间的竞态。
- 行程详情包含出行时间和地点，不写入通用接口日志正文。

## 10. 常规工程机制的处理原则

重试、幂等、软删除、同步锁、版本控制和补偿都属于正常工程能力，不应一概视为过度设计。
是否启用应根据实际业务风险决定，而不是只追求最少的表或最少的代码。

本功能默认的工程处理：

| 能力 | 当前处理 |
| --- | --- |
| 错误重试 | 同步 CRUD 失败直接返回明确错误；需要自动重试时沿用项目统一网络层 |
| 重复提交 | 前端提交期间禁用按钮；如后端确认存在重复创建风险，再增加请求幂等标识 |
| 删除 | 采用软删除，保留 `deleted_at`，为后续恢复和排障留出空间 |
| 并发修改 | 单用户低频 CRUD 先按最后写入生效；出现明确多端冲突需求时增加 `version` 乐观锁 |
| 排序一致性 | 使用数据库事务保证批次原子性 |
| 补偿任务 | 当前没有跨服务或异步状态流转，不单独建设补偿链路 |

这里避免的不是“重试”或“幂等”这些正常概念，而是没有业务场景、仅为一个理论边界就引入
独立重试系统、消息队列和多层补偿表。机制本身正常，是否落地由需求决定。

## 11. 测试方案

### 11.1 Service 单测

- 创建时使用 JWT 用户，忽略请求体用户字段。
- 创建时自动分配末尾 `index_order` 并保留生成的 `id`。
- 编辑本人行程成功。
- 编辑他人行程失败。
- 删除本人成功并写入 `deleted_at`。
- 删除后的行程不再出现在列表中。
- 删除他人行程失败。
- 重排按数组位置生成顺序。
- 重排存在重复 ID、缺失 ID、额外 ID 时整批失败且不写库。
- 空列表重排是幂等成功。

### 11.2 Controller 单测

- 五个路由的 `Result.code` 和响应结构。
- 缺少路径 ID、非法 JSON、非法日期时间。
- `data` 为数组而不是分页对象。

### 11.3 Mapper/数据库联调

- `useGeneratedKeys` 正确回填 `id`。
- `DATE/TIME` 与 Java `LocalDate/LocalTime` 正确映射。
- 排序 SQL 只更新当前用户记录。
- `user_id` 不存在时不会误更新其他行。

### 11.4 Flutter 联调验收

1. 首次进入面板，`/travel/list` 返回 200 和数组。
2. 手动新增一条行程。
3. 不刷新页面，立即编辑和删除新增项，确认 `id` 已回填。
4. 新增多条后横向拖拽，杀掉 App 再进入，顺序保持一致。
5. 用用户 A 的 JWT 请求用户 B 的行程 ID，返回无权限。
6. 构造缺失 ID/重复 ID 的排序请求，数据顺序不变。
7. 接口失败时前端本地顺序和卡片能够回滚。

## 12. 实施步骤

1. 新增 `travel` 表和迁移 SQL。
2. 新增 `Travel` 和 `TravelVO`。
3. 新增 `TravelMapper.java` 和 `TravelMapper.xml`。
4. 实现 `TravelService` 的 CRUD 与事务重排。
5. 实现 `TravelController` 五个路由。
6. 增加 Service/Controller 单测。
7. 修正 Flutter 新增、编辑、删除和排序的错误处理与 ID 回填。
8. 本地 MySQL 执行迁移并完成接口联调。
9. 在真机完成新增、编辑、删除、重排和跨用户鉴权验收。

## 13. 完成标准

- 五个接口全部返回统一 `Result`。
- 所有读写都受 JWT 用户约束。
- 新增后立即具备可编辑、可删除的数据库 ID。
- 重排是原子的，异常请求不会产生部分顺序。
- App 启动时 `/travel/list` 不再是 404。
- 重启 App 后拖拽顺序保持。
- 跨用户访问测试全部失败为无权限，而不是返回他人数据。

## 14. 实施记录

更新时间：2026-12-12

已完成：

- 新增 `travel` 表、`docs/schema.sql` 与独立迁移
  `docs/migrations/20261212_travel.sql`。
- 新增 `TravelController`、`TravelService`、`TravelMapper`、`Travel` 和
  `TravelVO`，五个接口均要求 JWT 并按 `userId` 限定资源。
- 创建返回数据库生成 ID；编辑覆盖完整行程字段；删除写入 `deleted_at`；
  重排在事务内锁定并校验当前用户完整 ID 集后按数组位置更新。
- Flutter 保存等待服务端响应并回填 `id/index_order`；编辑、删除和排序失败会
  回滚；重排显式发送 `toJson()` 数组；保存前校验必填项与日期时间格式。
- `TripModel.fromJson` 对嵌套对象缺失或类型异常做了防御性处理。

验证结果：

- `mvn test`：22 个测试通过。
- Flutter 定向 `analyze`：无问题；`test/trip_card_model_test.dart` 3 个测试通过。
- 本地 MySQL 执行迁移并重复执行确认幂等；DBX 核对表结构与清理状态。
- 使用本地 dev 短信登录取得真实 JWT，完成创建、编辑、重排、越权删除和软删除
  过滤的接口 smoke test。

尚未完成：

- Flutter 真机上的拖拽手感、失败提示和断网回滚验收。
- 面板整体冷启动验收；清单接口仍未实现，因此面板仍可能保留清单相关 404。
