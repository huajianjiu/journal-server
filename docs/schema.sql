-- =============================================================================
-- journal-server 建表脚本（仓库内唯一可信来源）
-- =============================================================================
-- 依据 src/main/resources/mapper/*.xml 与 src/main/java/com/uuorb/journal/model/*.java
-- 逐列核对生成：数据库列名使用下划线，MyBatis 已开启
-- map-underscore-to-camel-case: true，自动映射为 Java 驼峰属性。
--
-- 执行方式（MySQL 8，库名 journal）：
--   1) 容器里的 MySQL（最常见的本地开发方式）：
--        docker exec -i mysql mysql -uroot -p*** < docs/schema.sql
--   2) 本机 mysql 客户端：
--        mysql -uroot -p*** < docs/schema.sql
--   3) 也可以直接复制文件内容到任意 MySQL 客户端执行。
--
-- 说明：
--   * 脚本幂等：CREATE DATABASE / CREATE TABLE 均带 IF NOT EXISTS，可重复执行；
--     已存在的表不会被修改，需要改列请显式写 ALTER。
--   * 表：users / activity / activity_user_rel / expense / user_log / system_config /
--     travel / checklist_trip / checklist_item_library / checklist_trip_item /
--     checklist_template / checklist_template_item / expense_custom_type。
--   * model 里的 creatorName / totalExpense / totalIncome / userNickname / userAvatar /
--     expenseList / userList 等字段是查询时 JOIN / 子查询 / collection 装配出来的，
--     不是物理列，无需建列。
-- =============================================================================

SET NAMES utf8mb4;

CREATE DATABASE IF NOT EXISTS `journal`
  DEFAULT CHARACTER SET utf8mb4
  COLLATE utf8mb4_general_ci;

USE `journal`;

-- 用户
CREATE TABLE IF NOT EXISTS `users`
(
    `id`                  INT AUTO_INCREMENT PRIMARY KEY,
    `user_id`             VARCHAR(64)  NOT NULL COMMENT '业务主键',
    `nickname`            VARCHAR(255)          DEFAULT NULL,
    `avatar_url`          VARCHAR(512)          DEFAULT NULL,
    `ai_avatar_url`       VARCHAR(512)          DEFAULT NULL,
    `openid`              VARCHAR(128)          DEFAULT NULL,
    `union_id`            VARCHAR(128)          DEFAULT NULL,
    `apple_id`            VARCHAR(128)          DEFAULT NULL,
    `telephone`           VARCHAR(32)           DEFAULT NULL,
    `vip`                 TINYINT(1)   NOT NULL DEFAULT 0,
    `vip_expire_time`     DATETIME              DEFAULT NULL,
    `current_activity_id` VARCHAR(64)           DEFAULT NULL,
    `opening_statement`   TEXT,
    `salutation`          VARCHAR(64)           DEFAULT NULL COMMENT 'AI 称呼',
    `relationship`        VARCHAR(64)           DEFAULT NULL COMMENT 'AI 关系',
    `personality`         VARCHAR(255)          DEFAULT NULL COMMENT 'AI 性格',
    `last_login_time`     DATETIME              DEFAULT NULL,
    `create_time`         DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time`         DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY `uk_user_id` (`user_id`),
    KEY `idx_telephone` (`telephone`),
    KEY `idx_openid` (`openid`),
    KEY `idx_union_id` (`union_id`),
    KEY `idx_apple_id` (`apple_id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='用户';

-- 账本
CREATE TABLE IF NOT EXISTS `activity`
(
    `id`               INT AUTO_INCREMENT PRIMARY KEY,
    `activity_id`      VARCHAR(64)    NOT NULL,
    `activity_name`    VARCHAR(255)            DEFAULT NULL,
    `budget`           DECIMAL(12, 2)           DEFAULT NULL,
    `remaining_budget` DECIMAL(12, 2)           DEFAULT NULL,
    `activated`        TINYINT(1)     NOT NULL DEFAULT 1,
    `user_id`          VARCHAR(64)    NOT NULL COMMENT '创建者',
    `create_time`      DATETIME       NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time`      DATETIME       NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY `uk_activity_id` (`activity_id`),
    KEY `idx_user_id` (`user_id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='账本';

-- 账本成员关系
CREATE TABLE IF NOT EXISTS `activity_user_rel`
(
    `id`          INT AUTO_INCREMENT PRIMARY KEY,
    `activity_id` VARCHAR(64) NOT NULL,
    `user_id`     VARCHAR(64) NOT NULL,
    `create_time` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY `uk_activity_user` (`activity_id`, `user_id`),
    KEY `idx_user_id` (`user_id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='账本成员关系';

-- 账单
CREATE TABLE IF NOT EXISTS `expense`
(
    `id`           INT AUTO_INCREMENT PRIMARY KEY,
    `expense_id`   VARCHAR(64)   NOT NULL,
    `type`         VARCHAR(64)            DEFAULT NULL COMMENT '分类',
    `price`        DOUBLE        NOT NULL DEFAULT 0 COMMENT '金额',
    `label`        VARCHAR(512)           DEFAULT NULL COMMENT '备注',
    `positive`     TINYINT(1)    NOT NULL DEFAULT 0 COMMENT '0 支出 1 收入',
    `user_id`      VARCHAR(64)   NOT NULL,
    `activity_id`  VARCHAR(64)   NOT NULL,
    `expense_time` DATETIME               DEFAULT NULL COMMENT '账单日期',
    `create_time`  DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time`  DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY `uk_expense_id` (`expense_id`),
    KEY `idx_activity_id` (`activity_id`),
    KEY `idx_user_id` (`user_id`),
    KEY `idx_create_time` (`create_time`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='账单';

-- 接口访问日志（LogAspect 写入）
CREATE TABLE IF NOT EXISTS `user_log`
(
    `id`            INT AUTO_INCREMENT PRIMARY KEY,
    `user_id`       VARCHAR(64)  DEFAULT NULL,
    `create_time`   DATETIME     DEFAULT CURRENT_TIMESTAMP,
    `duration`      BIGINT       DEFAULT NULL,
    `http_method`   VARCHAR(16)  DEFAULT NULL,
    `params`        TEXT,
    `function_name` VARCHAR(255) DEFAULT NULL,
    `url`           VARCHAR(512) DEFAULT NULL,
    `ip`            VARCHAR(64)  DEFAULT NULL
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='接口访问日志';

-- 系统配置（user_id = 'system' 一批配置行）
CREATE TABLE IF NOT EXISTS `system_config`
(
    `id`      INT AUTO_INCREMENT PRIMARY KEY,
    `user_id` VARCHAR(64)   NOT NULL DEFAULT 'system',
    `key`     VARCHAR(128)  NOT NULL,
    `value`   VARCHAR(1024) DEFAULT NULL,
    UNIQUE KEY `uk_user_key` (`user_id`, `key`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='系统配置';

-- 用户行程（软删除）
CREATE TABLE IF NOT EXISTS `travel`
(
    `id`                 INT AUTO_INCREMENT PRIMARY KEY,
    `user_id`            VARCHAR(64)  NOT NULL COMMENT '所属用户',
    `type`               VARCHAR(16)  NOT NULL COMMENT 'Train / Flight',
    `status`             VARCHAR(32)  NOT NULL DEFAULT 'Pending',
    `transport_number`   VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '车次/航班号',
    `transport_duration` VARCHAR(32)  NOT NULL DEFAULT '' COMMENT '展示时长',
    `dep_city`           VARCHAR(64)  NOT NULL DEFAULT '',
    `dep_station`        VARCHAR(128)          DEFAULT NULL,
    `dep_time`           TIME         NOT NULL,
    `dep_date`           DATE         NOT NULL,
    `dep_gate`           VARCHAR(64)           DEFAULT NULL,
    `arr_city`           VARCHAR(64)  NOT NULL DEFAULT '',
    `arr_station`        VARCHAR(128)          DEFAULT NULL,
    `arr_time`           TIME         NOT NULL,
    `day_diff`           SMALLINT     NOT NULL DEFAULT 0,
    `seat_class`         VARCHAR(64)           DEFAULT NULL,
    `seat_detail`        VARCHAR(64)           DEFAULT NULL,
    `remark`             VARCHAR(512)          DEFAULT NULL,
    `index_order`        INT          NOT NULL DEFAULT 0,
    `create_time`        DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time`        DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP
                                      ON UPDATE CURRENT_TIMESTAMP,
    `deleted_at`         DATETIME              DEFAULT NULL,
    KEY `idx_travel_user_order` (`user_id`, `deleted_at`, `index_order`, `id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='用户行程';

-- 用户背包清单
CREATE TABLE IF NOT EXISTS `checklist_trip`
(
    `id`          INT AUTO_INCREMENT PRIMARY KEY,
    `user_id`     VARCHAR(64)  NOT NULL,
    `name`        VARCHAR(128) NOT NULL,
    `is_current`  TINYINT(1)   NOT NULL DEFAULT 0,
    `create_time` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP
                               ON UPDATE CURRENT_TIMESTAMP,
    `deleted_at`  DATETIME              DEFAULT NULL,
    KEY `idx_checklist_trip_user`
        (`user_id`, `deleted_at`, `is_current`, `id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='用户背包清单';

-- 用户背包物品库
CREATE TABLE IF NOT EXISTS `checklist_item_library`
(
    `id`          INT AUTO_INCREMENT PRIMARY KEY,
    `user_id`     VARCHAR(64)   NOT NULL,
    `name`        VARCHAR(128)  NOT NULL,
    `category`    VARCHAR(64)   NOT NULL DEFAULT '其它',
    `icon`        VARCHAR(64)            DEFAULT NULL,
    `img`         VARCHAR(1024)          DEFAULT NULL,
    `create_time` DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time` DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP
                                ON UPDATE CURRENT_TIMESTAMP,
    `deleted_at`  DATETIME               DEFAULT NULL,
    KEY `idx_checklist_item_user`
        (`user_id`, `deleted_at`, `category`, `id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='用户背包物品库';

-- 背包清单物品
CREATE TABLE IF NOT EXISTS `checklist_trip_item`
(
    `id`          INT AUTO_INCREMENT PRIMARY KEY,
    `trip_id`     INT          NOT NULL,
    `item_name`   VARCHAR(128) NOT NULL,
    `quantity`    INT          NOT NULL DEFAULT 1,
    `is_packed`   TINYINT(1)   NOT NULL DEFAULT 0,
    `index_order` INT          NOT NULL DEFAULT 0,
    `create_time` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP
                               ON UPDATE CURRENT_TIMESTAMP,
    `deleted_at`  DATETIME              DEFAULT NULL,
    KEY `idx_checklist_trip_item`
        (`trip_id`, `deleted_at`, `index_order`, `id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='背包清单物品';

-- 背包清单模板
CREATE TABLE IF NOT EXISTS `checklist_template`
(
    `id`          INT AUTO_INCREMENT PRIMARY KEY,
    `user_id`     VARCHAR(64)  NOT NULL,
    `name`        VARCHAR(128) NOT NULL,
    `description` VARCHAR(512)          DEFAULT NULL,
    `category`    VARCHAR(64)  NOT NULL DEFAULT '其它',
    `create_time` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP
                               ON UPDATE CURRENT_TIMESTAMP,
    `deleted_at`  DATETIME              DEFAULT NULL,
    KEY `idx_checklist_template_user`
        (`user_id`, `deleted_at`, `category`, `id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='背包清单模板';

-- 模板内的物品快照
CREATE TABLE IF NOT EXISTS `checklist_template_item`
(
    `id`          INT AUTO_INCREMENT PRIMARY KEY,
    `template_id` INT           NOT NULL,
    `item_id`     INT                    DEFAULT NULL COMMENT '来源物品库 ID',
    `item_name`   VARCHAR(128)  NOT NULL,
    `category`    VARCHAR(64)   NOT NULL DEFAULT '其它',
    `img`         VARCHAR(1024)          DEFAULT NULL,
    `quantity`    INT           NOT NULL DEFAULT 1,
    `index_order` INT           NOT NULL DEFAULT 0,
    `create_time` DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time` DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP
                                ON UPDATE CURRENT_TIMESTAMP,
    `deleted_at`  DATETIME               DEFAULT NULL,
    KEY `idx_checklist_template_item`
        (`template_id`, `deleted_at`, `index_order`, `id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='背包清单模板物品';

-- 用户自定义账单分类
CREATE TABLE IF NOT EXISTS `expense_custom_type`
(
    `id`          INT AUTO_INCREMENT PRIMARY KEY,
    `user_id`     VARCHAR(64) NOT NULL,
    `type_name`   VARCHAR(64) NOT NULL,
    `type`        VARCHAR(16) NOT NULL COMMENT 'expense / income',
    `create_time` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP
                              ON UPDATE CURRENT_TIMESTAMP,
    `deleted_at`  DATETIME             DEFAULT NULL,
    KEY `idx_expense_custom_type_user`
        (`user_id`, `deleted_at`, `type`, `id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='用户自定义账单分类';
