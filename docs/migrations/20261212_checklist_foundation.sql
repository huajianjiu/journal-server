-- 2026-12-12 背包清单第一阶段：清单壳与物品库
-- 可重复执行；不会修改或删除已有数据。

SET NAMES utf8mb4;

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
