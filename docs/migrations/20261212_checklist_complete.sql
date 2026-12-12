-- 2026-12-12 背包清单完整能力：清单物品、模板与模板物品
-- 可重复执行；不会修改或删除已有数据。

SET NAMES utf8mb4;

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
