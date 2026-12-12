# 背包清单完整能力技术方案

状态：已实施（清单物品、装箱、current 切换、删除、模板 CRUD/复制/实例化均已完成）

前置功能：`checklist-foundation-design.md` 中的清单壳与物品库。

本方案把剩余背包清单能力合并为一个完整功能域：

- 编辑清单和物品。
- 装箱状态。
- 切换、删除当前清单。
- 模板增删改查与复制。
- 从模板创建清单。

实现时仍可拆成后端、前端和联调几个步骤，但接口和数据模型一次设计完整。

## 1. 用户流程

### 1.1 组装清单

1. 用户从物品库选择物品。
2. 客户端将其合并到当前清单的 `itemList`。
3. 新旧物品通过完整清单更新接口一起提交。
4. 服务端保留已有物品 ID，插入新物品，软删除被移除的物品。

### 1.2 装箱

1. 用户在面板中勾选物品或拖入箱子。
2. 客户端更新 UI，并调用单项装箱接口。
3. 失败时回滚该物品状态。

### 1.3 清单切换与删除

- “设为当前清单”只修改清单状态。
- 删除清单时软删除其物品。
- 删除当前清单后，优先选择一条剩余清单设为当前；没有剩余清单则当前为空。

### 1.4 模板

1. 用户创建模板，设置名称、描述和分类。
2. 从物品库向模板添加物品。
3. 调整数量后整体保存模板。
4. 可复制模板。
5. 使用模板时输入新清单名称，服务端复制模板明细生成清单。

## 2. 数据表

### 2.1 清单物品

```sql
CREATE TABLE IF NOT EXISTS `checklist_trip_item`
(
    `id`          INT AUTO_INCREMENT PRIMARY KEY,
    `trip_id`     INT NOT NULL,
    `item_name`   VARCHAR(128) NOT NULL,
    `quantity`    INT NOT NULL DEFAULT 1,
    `is_packed`   TINYINT(1) NOT NULL DEFAULT 0,
    `index_order` INT NOT NULL DEFAULT 0,
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
                           ON UPDATE CURRENT_TIMESTAMP,
    `deleted_at`  DATETIME DEFAULT NULL,
    KEY `idx_checklist_trip_item`
        (`trip_id`, `deleted_at`, `index_order`, `id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='背包清单物品';
```

### 2.2 清单模板

```sql
CREATE TABLE IF NOT EXISTS `checklist_template`
(
    `id`          INT AUTO_INCREMENT PRIMARY KEY,
    `user_id`     VARCHAR(64) NOT NULL,
    `name`        VARCHAR(128) NOT NULL,
    `description` VARCHAR(512) DEFAULT NULL,
    `category`    VARCHAR(64) NOT NULL DEFAULT '其它',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
                           ON UPDATE CURRENT_TIMESTAMP,
    `deleted_at`  DATETIME DEFAULT NULL,
    KEY `idx_checklist_template_user`
        (`user_id`, `deleted_at`, `category`, `id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='背包清单模板';
```

### 2.3 模板物品

```sql
CREATE TABLE IF NOT EXISTS `checklist_template_item`
(
    `id`          INT AUTO_INCREMENT PRIMARY KEY,
    `template_id` INT NOT NULL,
    `item_id`     INT DEFAULT NULL COMMENT '来源物品库 ID',
    `item_name`   VARCHAR(128) NOT NULL,
    `category`    VARCHAR(64) NOT NULL DEFAULT '其它',
    `img`         VARCHAR(1024) DEFAULT NULL,
    `quantity`    INT NOT NULL DEFAULT 1,
    `index_order` INT NOT NULL DEFAULT 0,
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
                           ON UPDATE CURRENT_TIMESTAMP,
    `deleted_at`  DATETIME DEFAULT NULL,
    KEY `idx_checklist_template_item`
        (`template_id`, `deleted_at`, `index_order`, `id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='背包清单模板物品';
```

模板物品保存名称、分类和图片快照。物品库之后改名或删除，不会破坏已创建模板。

## 3. 接口清单

### 3.1 清单物品与当前状态

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| POST | `/checklist/trip/update` | 更新清单名称和完整物品列表 |
| POST | `/checklist/trip/toggle` | query：`tripItemId/isPacked`，切换单项装箱 |
| PUT | `/checklist/trip/toggle/{tripId}` | 切换当前清单 |
| POST | `/checklist/trip/delete/{id}` | 删除清单及其物品 |

### 3.2 模板

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/checklist/template/list` | 获取当前用户模板及模板物品 |
| POST | `/checklist/template/create` | 创建模板 |
| POST | `/checklist/template/update` | 更新模板信息和完整物品列表 |
| POST | `/checklist/template/delete/{id}` | 软删除模板及模板物品 |
| POST | `/checklist/template/copy/{id}` | 深复制模板 |
| POST | `/checklist/trip/instantiate` | 从模板创建正式清单 |

所有接口都使用 `@Authorization`，用户 ID 只从 JWT 获取。

## 4. 关键接口语义

### 4.1 更新清单

请求：

```json
{
  "id": 12,
  "name": "出差",
  "itemList": [
    {
      "id": 31,
      "tripId": 12,
      "itemName": "身份证",
      "isPacked": false,
      "quantity": 1
    },
    {
      "id": 0,
      "tripId": 12,
      "itemName": "充电器",
      "isPacked": false,
      "quantity": 1
    }
  ]
}
```

服务端在一个事务中：

- 校验清单属于当前用户。
- `id=0` 插入新物品。
- 已有 ID 更新名称、数量和装箱状态。
- 请求中缺失的旧物品软删除。
- 按数组位置重写 `index_order`。
- 返回完整 `Trip`，带所有真实物品 ID。

拒绝重复物品 ID、同一清单内重复名称、数量不在 `1..999` 的请求。

### 4.2 装箱

- 通过 `checklist_trip_item JOIN checklist_trip` 校验归属。
- 只更新 `is_packed`。
- 接口幂等，重复提交相同值成功。
- 返回更新后的 `TripItem`。

### 4.3 切换当前清单

- 事务内锁定 `users` 行。
- 将当前用户的其他清单设为非当前。
- 将目标清单设为当前。
- 返回目标清单。
- 使用数据库行锁，不使用分布式锁。

### 4.4 模板更新

模板 JSON 继续使用现有字段：

```json
{
  "id": 5,
  "name": "周末旅行",
  "description": "两天一夜",
  "category": "旅行",
  "itemList": [
    {
      "id": 0,
      "itemId": 31,
      "itemName": "身份证",
      "category": "证件",
      "img": null,
      "quantity": 1
    }
  ]
}
```

规则：

- 模板物品使用与清单物品类似的增量协调。
- `itemId=0/null` 表示用户自定义快照。
- 有 `itemId` 时校验对应物品属于当前用户；模板仍保存名称、分类和图片快照。
- 返回完整模板和真实模板物品 ID。

### 4.5 复制模板

- 校验源模板属于当前用户。
- 新名称必填，不能超过 128 字符。
- 深复制模板和全部有效模板物品。
- 返回新模板对象。

### 4.6 从模板实例化

请求：

```json
{
  "sourceTemplateId": 5,
  "name": "上海出差"
}
```

服务端：

- 校验模板属于当前用户。
- 从数据库读取模板物品，不信任客户端额外传入的 `itemList`。
- 将模板物品复制为新的 `checklist_trip_item` 快照。
- 若用户没有当前清单，新清单设为当前；否则不自动抢当前。
- 整个操作在一个事务内完成。

## 5. 前端调整

### 5.1 清单

- 更新完整清单后使用服务端返回对象，替换本地数据。
- 新物品 `id=0` 保存后必须回填真实 ID。
- 装箱失败回滚单个物品状态。
- 切换当前、删除清单成功后刷新主面板。
- 删除失败保留原清单。

### 5.2 模板

- 所有新增、更新、删除和复制都检查业务 `code`。
- 更新模板后使用服务端返回的完整模板。
- 模板列表请求失败时清空或保留明确错误状态，不访问空的 `data['data']`。
- 修复当前 `addItemsToTemplate` 把物品库 ID 当成模板物品 ID 的问题。
- 实例化请求不再依赖客户端提交的 `itemList`，只传模板 ID 和新名称。

### 5.3 操作防重

- 更新清单、装箱、切换当前、删除和模板保存期间增加简单提交锁。
- 不建立幂等表；对低频用户操作使用前端防重复提交和服务端条件更新即可。

## 6. 事务与鉴权

- 清单更新、模板更新、复制、实例化、删除均使用事务。
- 写 SQL 直接包含当前用户条件。
- 物品通过所属清单/模板进行联表归属校验。
- 软删除不物理清除数据。
- 模板实例化从服务端模板快照复制，避免客户端篡改明细。

## 7. 测试与验收

后端至少覆盖：

- 新增物品返回真实 ID。
- 更新清单保留旧项 ID、软删除移除项。
- 重复 ID、重复名称和错误数量整批失败。
- 装箱幂等且不能跨用户。
- 切换当前只保留一个当前清单。
- 删除当前清单后的当前清单选择。
- 模板增删改查、复制、实例化及跨用户拒绝。
- 模板实例化不受客户端伪造 `itemList` 影响。

Flutter 至少验证：

- 从物品库加入清单后立刻装箱可正常工作。
- 更新失败能恢复完整快照。
- 模板物品选择和数量修改后 ID 不混乱。
- 模板实例化后进入新清单。
- 删除和切换当前失败时界面不提前变化。

## 8. 实施切片

1. 增加三张表、迁移 SQL 和 `schema.sql`。
2. 实现清单物品更新、装箱、切换当前和删除。
3. 实现模板 CRUD、复制和实例化。
4. 增加后端测试。
5. 修正 Flutter 清单与模板状态管理。
6. 完成真实 MySQL/JWT 联调和面板验收。

## 9. 完成标准

- 清单可从物品库组装并完成装箱。
- 清单与模板的物品 ID、数量、顺序和状态持久化稳定。
- 模板能够复制并创建独立清单，后续模板变化不影响已创建清单。
- 所有操作严格限制为 JWT 用户数据。
- App 启动和进入背包清单流程时不再产生 `/checklist` 路由 404。

## 10. 实施记录

更新时间：2026-12-12

已完成：

- 新增 `checklist_trip_item`、`checklist_template`、`checklist_template_item`
  三张表及幂等迁移。
- 清单更新采用事务内增量协调：保留已有 ID、插入新项、软删除缺失项，并重写顺序。
- 装箱、切换 current、删除清单及当前清单回退全部使用数据库事务和行锁。
- 模板创建、更新、删除、复制和实例化完成；模板保存名称/分类/图片快照。
- 模板实例化只读取服务端模板明细，忽略客户端提交的 `itemList`。
- Flutter 使用服务端返回对象替换本地状态，修复模板持久 ID 与物品库 `itemId`
  混用，更新失败时保留原快照，操作期间防止重复提交。

验证结果：

- `mvn test`：62 个测试通过。
- Flutter 清单、模板、行程及识别相关测试：30 个通过；定向 `analyze` 无问题。
- iOS Debug（无签名）构建成功。
- DBX 实际执行三张表 DDL 并核对组合索引。
- 真实 JWT smoke 验证清单增量 ID、软删除移除项、装箱幂等、current 切换与删除
  回退、模板快照、复制、删除及实例化；四类跨用户操作均返回 405。

未完成：

- Flutter 真机上的清单组装、模板管理和装箱交互验收。
- Android Debug APK 仍受项目既有 Gradle/AGP 与当前 Flutter 版本不兼容阻塞。
