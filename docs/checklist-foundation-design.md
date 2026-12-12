# 背包清单第一阶段：清单壳与物品库

状态：第一阶段已实施（清单壳、启动空态与物品库 CRUD 已完成）

目标：先解决面板仍存在的清单启动 404，并建立后续“清单模板”和“装箱物品”共同依赖的
清单主表与物品库。

## 1. 本阶段范围

实现：

- `GET /checklist/trip/list`
- `GET /checklist/trip/detail/current`
- `GET /checklist/trip/detail/{tripId}`
- `POST /checklist/trip/create`
- `GET /checklist/item/list/all`
- `POST /checklist/item/add`
- `POST /checklist/item/update`
- `POST /checklist/item/delete/{id}`

暂不实现：

- 清单改名、删除。
- 切换当前清单。
- 向清单加入物品。
- 修改物品数量。
- 装箱状态切换。
- 清单模板。
- 从模板实例化清单。

这些操作依赖本阶段建立的表，但不是启动页面和物品库的阻塞项。

## 2. 当前问题

### 2.1 启动 404

面板初始化会调用：

```text
GET /checklist/trip/list
GET /checklist/trip/detail/current
```

服务端当前没有 `/checklist` 路由，两个请求均返回 404。

### 2.2 当前前端空状态不安全

`MissionController.loadItems()` 当前会执行：

```dart
currentTrip.value = Trip.fromJson(data['data']);
```

如果用户还没有清单，后端返回 `data: null` 时这里会解析失败。本阶段必须让空清单成为正常状态。

### 2.3 新增物品 ID 不可靠

`ItemLibraryController.addItem()` 当前用本地时间戳造一个临时 ID，没有使用后端返回值。
这样新增后立即编辑或删除会使用错误 ID。本阶段必须改为等待后端并回填真实对象。

### 2.4 物品库异常处理不完整

当前 `fetchItems()` 直接访问 `data['data']`，网络层返回 `null` 时会出现二次异常；
删除接口也不检查业务 `code` 就修改本地列表。本阶段一并修正。

## 3. 数据表

### 3.1 清单主表

```sql
CREATE TABLE IF NOT EXISTS `checklist_trip`
(
    `id`          INT AUTO_INCREMENT PRIMARY KEY,
    `user_id`     VARCHAR(64) NOT NULL,
    `name`        VARCHAR(128) NOT NULL,
    `is_current`  TINYINT(1) NOT NULL DEFAULT 0,
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
                           ON UPDATE CURRENT_TIMESTAMP,
    `deleted_at`  DATETIME DEFAULT NULL,
    KEY `idx_checklist_trip_user`
        (`user_id`, `deleted_at`, `is_current`, `id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='用户背包清单';
```

规则：

- 清单属于用户，不挂账本。
- 每个用户最多一个有效当前清单。
- 软删除通过 `deleted_at`。
- 第一阶段不创建默认清单，空列表和 `current: null` 都正常。

### 3.2 物品库

```sql
CREATE TABLE IF NOT EXISTS `checklist_item_library`
(
    `id`          INT AUTO_INCREMENT PRIMARY KEY,
    `user_id`     VARCHAR(64) NOT NULL,
    `name`        VARCHAR(128) NOT NULL,
    `category`    VARCHAR(64) NOT NULL DEFAULT '其它',
    `icon`        VARCHAR(64) DEFAULT NULL,
    `img`         VARCHAR(1024) DEFAULT NULL,
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
                           ON UPDATE CURRENT_TIMESTAMP,
    `deleted_at`  DATETIME DEFAULT NULL,
    KEY `idx_checklist_item_user`
        (`user_id`, `deleted_at`, `category`, `id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='用户背包物品库';
```

规则：

- 物品属于用户。
- 名称和分类都必填。
- 图片 URL 可空，仍由现有七牛直传生成。
- 删除分类不删除七牛文件；后续如有存储清理需求再单独处理。
- 第一阶段不限制同名物品，用户可能确实需要多个不同外观的同名物品。

## 4. 清单接口

### 4.1 清单 JSON

前端 `Trip.fromJson` 期望：

```json
{
  "id": 12,
  "name": "出差",
  "current": true,
  "itemList": []
}
```

第一阶段清单中没有物品操作，但必须返回 `itemList: []`，不能省略。

### 4.2 清单列表

`GET /checklist/trip/list`

返回 `data` 为数组。排序：

```text
is_current DESC, id ASC
```

空列表返回 `data: []`。

### 4.3 当前清单

`GET /checklist/trip/detail/current`

规则：

- 查询 JWT 用户的 `is_current=1 AND deleted_at IS NULL` 清单。
- 不存在时返回成功和 `data: null`。
- 不为了读接口而自动创建默认清单。

Flutter 必须把 `data: null` 当作“尚无清单”，清空 `currentTrip` 和 `tasks`。

### 4.4 指定清单

`GET /checklist/trip/detail/{tripId}`

规则：

- 只允许查询自己的清单。
- 不存在或不属于当前用户统一返回 `NOT_OWN_RESOURCE`。
- 返回 `itemList: []`。

### 4.5 创建清单

`POST /checklist/trip/create`

请求：

```json
{
  "name": "出差"
}
```

规则：

- 名称裁剪前后空格后不能为空，最大 128 字符。
- 用户当前没有清单时，新建项自动设为当前清单。
- 已有清单时，新建项 `is_current=false`。
- 使用数据库事务。
- 锁当前用户的 `users` 行后再判断是否为第一条，避免并发创建产生两个当前清单。
- 返回完整清单对象。

这里使用数据库行锁即可，不引入 Redis 或分布式锁。

## 5. 物品库接口

### 5.1 物品 JSON

```json
{
  "id": 31,
  "userId": "u123",
  "name": "身份证",
  "category": "证件",
  "icon": null,
  "img": null,
  "createTime": "2026-12-12 18:00:00"
}
```

字段保持 Flutter `ItemLibrary` 当前命名。

### 5.2 列表

`GET /checklist/item/list/all`

规则：

- 只返回 JWT 用户的数据。
- 排除软删除。
- 按 `category ASC, id ASC`。
- 空列表返回 `data: []`。

### 5.3 新增

`POST /checklist/item/add`

请求：

```json
{
  "name": "身份证",
  "category": "证件",
  "img": null
}
```

规则：

- `userId` 只能来自 JWT。
- 名称必填，最大 128 字符。
- 分类可空时默认“其它”，最大 64 字符。
- `img` 最大 1024 字符。
- 返回数据库插入后的完整对象，包含真实 ID 和创建时间。

### 5.4 更新

`POST /checklist/item/update`

请求：

```json
{
  "id": 31,
  "name": "护照",
  "category": "证件",
  "img": null
}
```

规则：

- `id` 必填。
- 条件更新必须同时包含 `user_id` 和 `deleted_at IS NULL`。
- 忽略客户端传入的 `userId`、`createTime`。
- 返回更新后的完整对象。

### 5.5 删除

`POST /checklist/item/delete/{id}`

规则：

- 软删除，写入 `deleted_at`。
- SQL 同时限制 `id + user_id + deleted_at IS NULL`。
- 受影响行数为 0 返回 `NOT_OWN_RESOURCE`。
- 成功后返回 `data: null`。

## 6. Java 结构

建议新增：

```text
controller/ChecklistController.java
controller/vo/TripChecklistVO.java
controller/vo/ChecklistItemVO.java
mapper/ChecklistTripMapper.java
mapper/ChecklistItemMapper.java
model/ChecklistTrip.java
model/ChecklistItem.java
service/ChecklistService.java

resources/mapper/ChecklistTripMapper.xml
resources/mapper/ChecklistItemMapper.xml
```

Controller 可以统一使用 `/checklist` 前缀，分为 trip 和 item 两组路由。

关键约定：

- 所有接口加 `@Authorization`。
- `@UserId` 是唯一用户来源。
- 列表查询和写操作均过滤软删除。
- Controller 只做参数校验和 `Result` 包装。
- 创建第一条清单的事务放在 Service。

## 7. 参数校验

| 字段 | 规则 |
| --- | --- |
| 清单 `name` | 必填，去空格，1..128 |
| 物品 `name` | 必填，去空格，1..128 |
| 物品 `category` | 可空，默认“其它”，1..64 |
| 物品 `img` | 可空，最大 1024 |
| 路径/body `id` | 必须大于 0 |

错误沿用现有 ResultStatus：

- 常规参数错误：`PARAM_VALID`
- 不存在或越权：`NOT_OWN_RESOURCE`

不为了这两个小表新增业务错误码。

## 8. Flutter 对接

### 8.1 启动空态

`MissionController.loadItems()`：

- 检查顶层 `code`。
- `data == null` 时设置 `currentTrip=null`、`tasks=[]`。
- 页面显示“尚无清单”，不要显示“所有物品都已装箱”。
- 清理失败时保留可重试空态，不把前一个用户的状态留着。

### 8.2 清单列表

`TripListController.fetchTrips()`：

- 当前代码兼容 `data` 为 List 或响应 Map，保留兼容但统一正确读取。
- 检查 `code`。
- 空列表正常显示。

### 8.3 物品库新增

- `addItem` 等待后端响应。
- 使用响应 `data` 替换本地临时对象。
- 提交期间禁用“完成”按钮，防止重复新增。
- 失败不向列表添加假对象。

### 8.4 物品库更新和删除

- 更新等待后端，成功后替换服务端返回对象。
- 删除等待后端，成功后再移除本地卡片。
- 业务失败时保留原卡片并提示。

### 8.5 图片上传

- 物品图片继续使用现有七牛直传。
- 修正当前硬编码 `userId="item_library"` 无实际用途的问题，可保留接口参数但从当前用户获取或移除以现有上传票据为准。
- 上传成功后再提交物品时只传公开 URL。

## 9. 安全与数据一致性

- 清单和物品所有 SQL 都带 `user_id`。
- 创建第一条清单在同事务中锁定用户行，保证只有一个当前清单。
- 更新、删除不采用“先查再无条件写”。
- 软删除后不再出现在任何普通查询。
- 物品图片仍由七牛直传，业务表只存 URL。

## 10. 测试

### 10.1 后端

- 空清单列表返回 `[]`。
- 当前清单不存在返回 `data:null`。
- 第一条清单创建后自动成为当前清单。
- 第二条清单创建后不是当前清单。
- 用户 A 不能读取/更新/删除用户 B 的清单或物品。
- 物品新增回填真实 ID。
- 软删除后列表和详情均不可见。
- 分类为空时默认“其它”。
- 名称空白被拒绝。

### 10.2 Flutter

- `data:null` 不会触发 `Trip.fromJson` 崩溃。
- 清单空态文案正确。
- 物品库加载失败时不发生第二次空引用异常。
- 新增物品使用后端 ID。
- 新增后立即编辑、删除使用正确 ID。
- 更新/删除失败保留原数据。

## 11. 实施顺序

1. 提交两张表和迁移 SQL，更新 `docs/schema.sql`。
2. 增加清单实体、Mapper、Service 和 4 个接口。
3. 增加物品实体、Mapper 和 4 个接口。
4. 增加后端测试。
5. 修正 Flutter 当前清单空态。
6. 修正物品库新增/更新/删除和提交防重。
7. 实际联调面板启动和物品库 CRUD。

## 12. 完成标准

- App 启动时 `/checklist/trip/list` 和 `detail/current` 不再 404。
- 没有清单时页面正常显示空态。
- 第一条清单可创建并成为当前清单。
- 物品库可新增、编辑、删除并持久化。
- 新物品立即编辑/删除使用数据库真实 ID。
- 跨用户访问全部拒绝。

## 13. 实施记录

更新时间：2026-12-12

已完成：

- 新增 `checklist_trip`、`checklist_item_library` 两张表及独立幂等迁移。
- 实现 4 个 `/checklist/trip/*` 和 4 个 `/checklist/item/*` 接口，全部使用
  JWT `userId` 限定数据范围。
- 第一条清单创建时锁定用户行并自动设为 current；后续创建不切换 current。
- 当前清单不存在时返回 `code=0/data=null`，Flutter 正常清空并显示空态。
- Flutter 物品新增使用服务端真实对象和 ID；更新、删除均等待成功后修改本地列表，
  失败保留原数据，提交期间禁止重复新增。

验证结果：

- `mvn test`：52 个测试通过。
- Flutter 清单、行程和图片识别相关测试：23 个通过；定向 `analyze` 无问题。
- iOS Debug（无签名）构建成功。
- DBX 实际执行两张表 DDL 并核对组合索引。
- 真实 JWT smoke 验证空态、两条清单 current 语义、物品新增/更新/删除、默认分类、
  真实 ID、软删除过滤和跨用户读取/更新/删除拒绝。

未完成：

- 清单改名、删除、切换 current。
- 向清单添加物品、修改数量、装箱状态切换。
- Flutter 真机上的清单创建与物品库完整交互验收。
