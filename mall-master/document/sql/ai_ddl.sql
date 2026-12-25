-- =============================================================
-- A线(AI智能电商) 新增表 DDL
-- 目标库: mall (MySQL 8.0.46)
-- 约定: 调用日志按 module 字段区分，A/B 两线共用 ai_call_log 一张表
-- =============================================================

CREATE TABLE IF NOT EXISTS `ai_call_log` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `module` VARCHAR(32) NOT NULL COMMENT '模块: chat/copy/search/reconcile/seckill',
  `provider` VARCHAR(32) DEFAULT NULL COMMENT 'dify/fastgpt/local',
  `api_path` VARCHAR(128) DEFAULT NULL,
  `cost_ms` INT DEFAULT NULL,
  `tokens` INT DEFAULT NULL,
  `success` TINYINT(1) NOT NULL DEFAULT 0,
  `fallback` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '是否触发降级',
  `error_msg` VARCHAR(512) DEFAULT NULL,
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_module_created` (`module`,`created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='AI调用日志(按module区分,两线共用)';

CREATE TABLE IF NOT EXISTS `ai_chat_session` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `member_id` BIGINT NOT NULL,
  `title` VARCHAR(128) DEFAULT NULL,
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_member` (`member_id`,`updated_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='AI导购会话';

CREATE TABLE IF NOT EXISTS `ai_chat_message` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `session_id` BIGINT NOT NULL,
  `role` VARCHAR(16) NOT NULL COMMENT 'user/assistant/system',
  `content` TEXT,
  `sku_ids` VARCHAR(512) DEFAULT NULL COMMENT '推荐SKU列表,JSON数组',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_session` (`session_id`,`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='AI导购消息';

CREATE TABLE IF NOT EXISTS `ai_search_feedback` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `member_id` BIGINT DEFAULT NULL,
  `keyword` VARCHAR(128) DEFAULT NULL,
  `request_id` VARCHAR(64) DEFAULT NULL COMMENT '关联一次检索用于评估',
  `sku_id` BIGINT DEFAULT NULL,
  `action` VARCHAR(16) NOT NULL COMMENT 'view/cart/buy',
  `score` DECIMAL(4,3) DEFAULT NULL,
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_request` (`request_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='检索反馈(用于recall评估)';
