-- 2026-12-12 行程 CRUD 与排序
-- 可重复执行；不会修改或删除已有数据。

SET NAMES utf8mb4;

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
