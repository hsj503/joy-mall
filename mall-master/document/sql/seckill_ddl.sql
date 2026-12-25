-- =============================================================
-- B线(高并发秒杀) 新增表 DDL
-- 目标库: mall (MySQL 8.0.46)
-- 一人一单由 uk_activity_member 唯一索引兜底，Redis Lua 预扣只做前置过滤
-- =============================================================

CREATE TABLE IF NOT EXISTS `seckill_activity` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `sku_id` BIGINT NOT NULL,
  `seckill_price` DECIMAL(10,2) NOT NULL,
  `stock` INT NOT NULL COMMENT '秒杀库存',
  `start_time` DATETIME NOT NULL,
  `end_time` DATETIME NOT NULL,
  `status` TINYINT NOT NULL DEFAULT 0 COMMENT '0未开始 1进行中 2已结束 3已下架',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_sku_time` (`sku_id`,`start_time`,`end_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='秒杀活动';

CREATE TABLE IF NOT EXISTS `seckill_order` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `activity_id` BIGINT NOT NULL,
  `member_id` BIGINT NOT NULL,
  `sku_id` BIGINT NOT NULL,
  `order_no` VARCHAR(64) NOT NULL,
  `seckill_price` DECIMAL(10,2) NOT NULL,
  `status` TINYINT NOT NULL DEFAULT 0 COMMENT '0排队中 1待支付 2已支付 3已关闭 4失败',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `paid_at` DATETIME DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_activity_member` (`activity_id`,`member_id`) COMMENT '一人一单幂等',
  UNIQUE KEY `uk_order_no` (`order_no`),
  KEY `idx_status_created` (`status`,`created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='秒杀订单';
