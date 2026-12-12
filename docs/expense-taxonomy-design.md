# 账单分类、检索与汇总模块技术方案

状态：已实施（自定义分类、检索、筛选、全量汇总与规范化合并均已完成）

目标：把当前分散在自定义分类、账单搜索、图表筛选和分类合并中的能力整理成一个完整模块。

## 1. 模块范围

包含：

- 用户自定义支出/收入分类的增删查。
- 当前账本账单的关键字检索。
- 按分类、日期读取账单。
- 用户可访问账本的全部账单汇总。
- 可解释的相似分类建议与分类合并。

不包含：

- 修改数据库中的内置分类。
- AI 自动分类接口 `/ai/type` 已补齐，并复用内置分类与当前用户自定义分类集合。
- 多用户协作审批。
- 财务科目、复式记账或预算重构。

## 2. 用户能力

### 2.1 自定义分类

用户在分类选择器中新增：

- 支出分类，例如“宠物”“房租”。
- 收入分类，例如“奖金”“报销”。

前端将后端返回的自定义分类与本地内置分类合并，再按用户本地排序展示。

### 2.2 账单检索

当前账本搜索框提示“搜索名称或金额”。服务端应支持：

- 备注 `label` 模糊匹配。
- 分类 `type` 模糊匹配。
- 金额 `price` 文本模糊匹配。

搜索结果继续使用现有分页结构。

### 2.3 图表和小票筛选

- 图表点击分类后，按分类读取当前账本的账单。
- 小票按日期读取当前账本的账单。

### 2.4 全部账单汇总

桑基图需要当前用户可访问账本中的账单，包括：

- 自己创建的账本。
- 自己已加入的账本。

不包含其他用户未加入账本的数据。

### 2.5 分类合并

识别可合并的分类，例如：

- `餐饮` 和 ` 餐饮 `。
- `交通` 和 `交通`（历史大小写/空格差异）。
- 已有自定义重复项。

本模块采用规范化后的完全匹配和建议，不额外调用大模型。

## 3. 数据表

新增 `expense_custom_type`：

```sql
CREATE TABLE IF NOT EXISTS `expense_custom_type`
(
    `id`          INT AUTO_INCREMENT PRIMARY KEY,
    `user_id`     VARCHAR(64) NOT NULL,
    `type_name`   VARCHAR(64) NOT NULL,
    `type`        VARCHAR(16) NOT NULL COMMENT 'expense / income',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
                           ON UPDATE CURRENT_TIMESTAMP,
    `deleted_at`  DATETIME DEFAULT NULL,
    KEY `idx_expense_custom_type_user`
        (`user_id`, `deleted_at`, `type`, `id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='用户自定义账单分类';
```

规则：

- 分类属于用户。
- 删除分类使用软删除。
- 删除分类配置不修改历史账单的 `expense.type`。
- `type` 只接受 `expense`、`income`。
- 同一用户、方向和规范化名称不创建重复项；Service 层统一校验。

## 4. 接口清单

### 4.1 自定义分类

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/expense/custom/type/list` | 返回当前用户自定义分类 |
| POST | `/expense/custom/type` | 新增分类 |
| DELETE | `/expense/custom/type?id={id}` | 软删除分类 |

新增请求：

```json
{
  "typeName": "宠物",
  "type": "expense"
}
```

列表数据：

```json
{
  "id": 12,
  "typeName": "宠物",
  "type": "expense"
}
```

### 4.2 检索与筛选

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/expense/list/{activityId}?pageNum=1&keyword=午餐` | 当前账本分页检索 |
| GET | `/expense/list/{activityId}/type?type=交通` | 按分类读取 |
| GET | `/expense/list/{activityId}/date?date=2026-12-12` | 按日期读取 |

所有接口必须先校验当前用户是账本创建者或成员。

### 4.3 全部账单

`GET /expense/all`

返回当前用户可访问账本的全部账单数组，供桑基图聚合。接口不返回其他用户未加入账本的数据。

为控制单次数据量，支持后续增加可选 `from/to`，但当前 Flutter 调用不需要传参数。

### 4.4 分类合并

`GET /expense/merge/suggest`

返回前端 `MergeSuggestion` 所需结构：

```json
{
  "id": "stable-hash",
  "targetName": "餐饮",
  "reason": "规范化后为同一分类",
  "candidates": [
    {
      "sourceName": " 餐饮 ",
      "count": 8,
      "previewItems": []
    }
  ]
}
```

`POST /expense/merge`

请求：

```json
{
  "targetType": "餐饮",
  "sourceTypes": [" 餐饮 ", "餐饮"]
}
```

服务端：

- 校验目标名称非空。
- 去除重复 source。
- 只更新当前用户可访问账本中的账单。
- `UPDATE expense SET type = target WHERE type IN (...) AND activity_id IN (可访问账本)`。
- 返回实际更新数量。

合并不会修改金额、账本或预算。

## 5. 后端实现

建议新增：

```text
controller/ExpenseTypeController.java 或并入 ExpenseController
mapper/ExpenseTypeMapper.java
model/ExpenseCustomType.java
service/ExpenseTypeService.java
resources/mapper/ExpenseTypeMapper.xml
```

现有 `ExpenseMapper` 扩展：

- 分页查询增加可选 `keyword`。
- 按分类、日期查询。
- 查询用户可访问账单。
- 查询用户可访问账单的分类分组和预览。
- 批量更新分类。

现有 `ExpenseService.queryList` 改成接收查询条件对象，避免为每种查询复制 Service。

## 6. SQL 与安全要点

- `keyword` 使用参数绑定，不拼接 SQL。
- 模糊搜索使用 `LIKE CONCAT('%', #{keyword}, '%')`。
- 金额匹配使用数据库转换后的文本，避免只支持完整数值。
- 分类/日期接口复用账本归属校验。
- `/expense/all` 和分类合并必须先限定可访问 `activity_id` 集合。
- 禁止按 `type` 全局更新所有用户账单。
- 分类删除只写 `deleted_at`。

## 7. Flutter 调整

### 7.1 自定义分类

- 新增成功后重新获取分类列表，使用服务端真实 ID。
- 删除前确认；等待业务 `code=0` 后再更新本地列表。
- 排序仍保存在本地；后端不接管用户分类排序。

### 7.2 搜索

- 保持 300ms 防抖。
- 搜索关键字作为分页请求条件，翻页时继续携带。
- 已有的请求 generation 防旧响应覆盖继续保留。

### 7.3 图表与小票

- 按分类/日期请求失败时显示可重试空态，不把失败当作“无数据”。

### 7.4 全量账单

- `/expense/all` 失败时不要对 `null` 做 `data['data']` 访问。
- 桑基图加载前显示 loading，失败显示重试。

### 7.5 分类合并

- 合并成功后重新加载账单或至少刷新相关列表。
- 不允许重复点击同一建议。
- 失败保留建议卡片并显示原因。

## 8. 测试与验收

后端重点：

- 自定义分类用户隔离和软删除。
- 空白、非法方向、重复分类拒绝。
- 删除分类不影响历史账单。
- 搜索能匹配备注、分类和金额，并正确分页。
- 分类/日期查询拒绝跨账本访问。
- `/expense/all` 不返回未加入账本数据。
- 分类合并只更新可访问账本并返回正确数量。

Flutter 重点：

- 新增分类后立即出现且 ID 与后端一致。
- 搜索翻页不混入旧关键字结果。
- 桑基图正确处理空数据和失败。
- 分类合并后页面数据更新。

## 9. 实施切片

1. 新增自定义分类表和迁移 SQL。
2. 实现自定义分类三接口。
3. 扩展账单查询条件与分类/日期接口。
4. 实现全量账单查询。
5. 实现合并建议与合并接口。
6. 修正 Flutter 分类、搜索、桑基图和合并状态。
7. 完成 MySQL/JWT 联调。

## 10. 完成标准

- 用户可以管理自己的自定义收支分类。
- 账单搜索和分类/日期筛选结果正确。
- 桑基图只使用用户可访问账本的数据。
- 分类合并可解释、可回显，并严格限制数据范围。
- 当前相关接口不再出现 404。

## 11. 实施记录

更新时间：2026-12-12

已完成：

- 新增 `expense_custom_type` 表及幂等迁移。
- 自定义分类新增、列表、软删除完成，按 JWT 用户隔离并按规范化名称查重。
- 账单分页查询支持 `keyword`，匹配备注、分类和金额文本。
- 按分类、日期读取账单已补齐，并复用账本查询权限校验。
- `/expense/all` 只返回当前用户创建或加入账本的账单。
- 合并建议按规范化名称精确分组，合并只更新可访问账本中与目标规范化名称一致的记录。
- Flutter 修复自定义分类真实结果、分页搜索、图表分类明细错误态、桑基图空值/失败态及合并防重复。

验证结果：

- `mvn test`：73 个测试通过。
- Flutter 分类、搜索、合并相关测试与 iOS Debug 构建通过。
- 真实 JWT/MySQL smoke 验证两页关键字搜索、金额匹配、分类/日期过滤、自定义分类
  软删除、跨账本拒绝、`/expense/all` 范围及合并范围。

未完成：

- Flutter 真机上的分类管理、图表详情、桑基图和智能合并交互验收。
- Android Debug APK 仍受项目既有 Gradle/AGP 与当前 Flutter 版本不兼容阻塞。

