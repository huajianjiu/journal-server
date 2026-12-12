-- 2026-12-12 账单分类、检索与汇总
-- 可重复执行；不会修改或删除已有数据。

SET NAMES utf8mb4;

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
