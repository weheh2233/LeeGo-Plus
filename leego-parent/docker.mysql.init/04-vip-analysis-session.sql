SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS `user_vip` (
    `id` BIGINT UNSIGNED PRIMARY KEY AUTO_INCREMENT COMMENT 'VIP记录ID',
    `user_id` BIGINT UNSIGNED NOT NULL COMMENT '用户ID',
    `status` TINYINT NOT NULL DEFAULT 1 COMMENT '状态: 0失效, 1启用',
    `start_at` DATETIME NOT NULL COMMENT '开始时间',
    `expires_at` DATETIME NOT NULL COMMENT '到期时间',
    `created_at` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `updated_at` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    UNIQUE KEY `uk_user_vip_user` (`user_id`),
    INDEX `idx_user_vip_status_time` (`status`, `start_at`, `expires_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='用户VIP资格表';

CREATE TABLE IF NOT EXISTS `analysis_session` (
    `id` BIGINT UNSIGNED PRIMARY KEY AUTO_INCREMENT COMMENT '会话主键',
    `session_id` VARCHAR(64) NOT NULL COMMENT '会话唯一标识',
    `analysis_id` VARCHAR(64) NOT NULL COMMENT '绑定的首次分析ID',
    `user_id` BIGINT UNSIGNED NOT NULL COMMENT '用户ID',
    `state` VARCHAR(32) NOT NULL DEFAULT 'ANALYSIS_QA' COMMENT '当前对话状态',
    `recommendation_context` JSON COMMENT '结构化推荐条件',
    `round_count` INT NOT NULL DEFAULT 0 COMMENT '推荐需求收集轮数',
    `user_message_count` INT NOT NULL DEFAULT 0 COMMENT '用户消息数量',
    `status` TINYINT NOT NULL DEFAULT 1 COMMENT '状态: 1正常, 0只读/关闭',
    `last_active_at` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '最后活跃时间',
    `created_at` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `updated_at` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    UNIQUE KEY `uk_analysis_session_id` (`session_id`),
    UNIQUE KEY `uk_analysis_session_user_analysis` (`user_id`, `analysis_id`),
    INDEX `idx_analysis_session_user_active` (`user_id`, `last_active_at`),
    INDEX `idx_analysis_session_analysis` (`analysis_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='商品分析追问会话表';

CREATE TABLE IF NOT EXISTS `analysis_session_message` (
    `id` BIGINT UNSIGNED PRIMARY KEY AUTO_INCREMENT COMMENT '消息主键/历史游标',
    `message_id` VARCHAR(64) NOT NULL COMMENT '业务消息标识',
    `analysis_session_id` BIGINT UNSIGNED NOT NULL COMMENT '所属会话主键',
    `client_request_id` VARCHAR(64) COMMENT '客户端幂等键',
    `role` VARCHAR(16) NOT NULL COMMENT 'USER / ASSISTANT',
    `message_type` VARCHAR(32) NOT NULL DEFAULT 'TEXT' COMMENT 'TEXT / PRODUCT_RECOMMENDATION / ERROR',
    `content` TEXT COMMENT '最终可见文本',
    `payload_json` JSON COMMENT '结构化载荷',
    `used_evidence_ids` JSON COMMENT '本轮采用证据ID',
    `tool_summary` JSON COMMENT '工具结果摘要',
    `status` VARCHAR(16) NOT NULL DEFAULT 'COMPLETED' COMMENT 'GENERATING / COMPLETED / FAILED',
    `created_at` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `updated_at` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    UNIQUE KEY `uk_analysis_message_id` (`message_id`),
    UNIQUE KEY `uk_analysis_message_request_role` (`analysis_session_id`, `client_request_id`, `role`),
    INDEX `idx_analysis_message_session_id` (`analysis_session_id`, `id`),
    INDEX `idx_analysis_message_session_created` (`analysis_session_id`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='商品分析追问消息表';
