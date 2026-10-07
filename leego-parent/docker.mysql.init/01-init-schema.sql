-- =====================================================
-- LeeGo 数据库初始化脚本 v2
-- 精简版：去除冗余字段，符合实际演示数据
-- =====================================================

SET NAMES utf8mb4;

-- -----------------------------------------------------
-- 1. 用户表
-- -----------------------------------------------------
CREATE TABLE IF NOT EXISTS `user` (
    `id` BIGINT UNSIGNED PRIMARY KEY AUTO_INCREMENT COMMENT '用户ID',
    `username` VARCHAR(50) NOT NULL UNIQUE COMMENT '用户名',
    `phone` VARCHAR(20) UNIQUE COMMENT '手机号',
    `email` VARCHAR(100) UNIQUE COMMENT '邮箱',
    `password_hash` VARCHAR(255) COMMENT '加密密码（可为空，表示未设置密码）',
    `gender` TINYINT NOT NULL DEFAULT 0 COMMENT '性别: 0未知, 1男, 2女',
    `avatar_url` VARCHAR(500) COMMENT '头像链接',
    `role` TINYINT NOT NULL DEFAULT 0 COMMENT '角色: 0普通用户, 1管理员',
    `status` TINYINT NOT NULL DEFAULT 1 COMMENT '账户状态: 0禁用, 1正常',
    `created_at` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `updated_at` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    INDEX `idx_phone` (`phone`),
    INDEX `idx_email` (`email`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='用户表';

-- -----------------------------------------------------
-- 2. 商品表（核心事实源）
-- -----------------------------------------------------
CREATE TABLE IF NOT EXISTS `product` (
    `id` BIGINT UNSIGNED PRIMARY KEY AUTO_INCREMENT COMMENT '商品ID',
    `product_code` VARCHAR(64) NOT NULL COMMENT '商品编码（来自演示数据的id）',
    `name` VARCHAR(200) NOT NULL COMMENT '商品名称',
    `brand` VARCHAR(100) COMMENT '品牌',
    `category` VARCHAR(100) COMMENT '分类（演示阶段使用字符串）',
    `main_image` VARCHAR(500) COMMENT '主图URL（可为空）',
    `description` TEXT COMMENT '商品详情描述',
    `specification` JSON COMMENT '规格参数',
    `search_count` INT UNSIGNED NOT NULL DEFAULT 0 COMMENT '被搜索次数',
    `created_at` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `updated_at` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    UNIQUE KEY `uk_product_code` (`product_code`),
    INDEX `idx_brand` (`brand`),
    INDEX `idx_category` (`category`),
    FULLTEXT INDEX `ft_name_brand_category` (`name`, `brand`, `category`) WITH PARSER ngram
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='商品表';

-- -----------------------------------------------------
-- 3. 平台表
-- -----------------------------------------------------
CREATE TABLE IF NOT EXISTS `platform` (
    `id` TINYINT UNSIGNED PRIMARY KEY COMMENT '平台ID',
    `code` VARCHAR(20) NOT NULL UNIQUE COMMENT '平台代码（jd/taobao/pdd/douyin）',
    `name` VARCHAR(50) NOT NULL COMMENT '平台名称',
    `logo_url` VARCHAR(500) COMMENT '平台Logo',
    `base_url` VARCHAR(200) COMMENT '平台域名',
    `is_active` TINYINT NOT NULL DEFAULT 1 COMMENT '是否启用'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='电商平台表';

-- 插入演示平台数据
INSERT INTO `platform` (`id`, `code`, `name`, `is_active`) VALUES
(1, 'jd', '京东', 1),
(2, 'taobao', '淘宝', 1),
(3, 'pdd', '拼多多', 1),
(4, 'douyin', '抖音', 1);

-- -----------------------------------------------------
-- 4. 平台价格表（包含店铺信息）
-- -----------------------------------------------------
CREATE TABLE IF NOT EXISTS `platform_price` (
    `id` BIGINT UNSIGNED PRIMARY KEY AUTO_INCREMENT COMMENT '主键ID',
    `product_id` BIGINT UNSIGNED NOT NULL COMMENT '商品ID',
    `platform_id` TINYINT UNSIGNED NOT NULL COMMENT '平台ID',
    `shop_name` VARCHAR(100) NOT NULL COMMENT '店铺名称',
    `price` DECIMAL(10,2) NOT NULL COMMENT '当前售价',
    `original_price` DECIMAL(10,2) COMMENT '原价/划线价',
    `sales` INT UNSIGNED COMMENT '销量',
    `product_url` VARCHAR(500) COMMENT '商品详情页链接',
    `is_available` TINYINT NOT NULL DEFAULT 1 COMMENT '是否在售',
    `updated_at` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '价格更新时间',
    FOREIGN KEY (`product_id`) REFERENCES `product`(`id`) ON DELETE CASCADE,
    FOREIGN KEY (`platform_id`) REFERENCES `platform`(`id`),
    UNIQUE KEY `uk_product_platform` (`product_id`, `platform_id`),
    INDEX `idx_platform` (`platform_id`),
    INDEX `idx_price` (`price`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='平台价格表';

-- -----------------------------------------------------
-- 5. 用户搜索记录
-- -----------------------------------------------------
CREATE TABLE IF NOT EXISTS `user_search_record` (
    `id` BIGINT UNSIGNED PRIMARY KEY AUTO_INCREMENT COMMENT '主键ID',
    `user_id` BIGINT UNSIGNED COMMENT '用户ID（可为空，表示未登录搜索）',
    `query_id` VARCHAR(64) COMMENT '本次查询ID(q_xxx),供分析接口引用',
    `keyword` VARCHAR(200) NOT NULL COMMENT '搜索关键词(规u范化后)',
    `budget` DECIMAL(10,2) COMMENT '用户预算',
    `result_count` INT UNSIGNED NOT NULL DEFAULT 0 COMMENT '返回结果数量',
    `result_product_ids` VARCHAR(2000) COMMENT '返回的商品ID列表(逗号分隔)',
    `index_version` VARCHAR(64) COMMENT '检索索引版本',
    `ranker_version` VARCHAR(64) COMMENT '业务重排版本',
    `created_at` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '搜索时间',
    `last_active_at` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '最近活跃时间',
    INDEX `idx_user` (`user_id`),
    INDEX `idx_query` (`query_id`),
    INDEX `idx_keyword` (`keyword`),
    INDEX `idx_created_at` (`created_at`),
    INDEX `idx_user_last_active` (`user_id`, `last_active_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='用户搜索记录表';

-- -----------------------------------------------------
-- 6. 用户收藏表
-- -----------------------------------------------------
CREATE TABLE IF NOT EXISTS `user_favorite` (
    `id` BIGINT UNSIGNED PRIMARY KEY AUTO_INCREMENT COMMENT '收藏记录ID',
    `user_id` BIGINT UNSIGNED NOT NULL COMMENT '用户ID',
    `product_id` BIGINT UNSIGNED NOT NULL COMMENT '商品ID',
    `product_name` VARCHAR(200) NOT NULL COMMENT '商品名称快照',
    `product_image` VARCHAR(500) COMMENT '商品图片快照',
    `min_price` DECIMAL(10,2) COMMENT '最低价格快照',
    `platform_prices` JSON COMMENT '各平台价格快照',
    `created_at` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '收藏时间',
    FOREIGN KEY (`user_id`) REFERENCES `user`(`id`) ON DELETE CASCADE,
    FOREIGN KEY (`product_id`) REFERENCES `product`(`id`) ON DELETE CASCADE,
    UNIQUE KEY `uk_user_product` (`user_id`, `product_id`),
    INDEX `idx_user` (`user_id`),
    INDEX `idx_created_at` (`created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='用户收藏表';

-- -----------------------------------------------------
-- 7. 用户反馈表
-- -----------------------------------------------------
CREATE TABLE IF NOT EXISTS `user_feedback` (
    `id` BIGINT UNSIGNED PRIMARY KEY AUTO_INCREMENT COMMENT '主键ID',
    `user_id` BIGINT UNSIGNED COMMENT '用户ID',
    `product_id` BIGINT UNSIGNED COMMENT '商品ID（可为空，表示通用反馈）',
    `feedback_type` TINYINT NOT NULL COMMENT '反馈类型: 1误判, 2漏报, 3价格错误, 4推荐不相关, 5其他',
    `content` TEXT COMMENT '反馈内容',
    `status` TINYINT NOT NULL DEFAULT 0 COMMENT '处理状态: 0待审核, 1已采纳, 2已拒绝',
    `created_at` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `processed_at` DATETIME COMMENT '处理时间',
    FOREIGN KEY (`user_id`) REFERENCES `user`(`id`) ON DELETE SET NULL,
    FOREIGN KEY (`product_id`) REFERENCES `product`(`id`) ON DELETE SET NULL,
    INDEX `idx_user` (`user_id`),
    INDEX `idx_product` (`product_id`),
    INDEX `idx_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='用户反馈表';

-- -----------------------------------------------------
-- 8. 商品AI分析表
-- -----------------------------------------------------
CREATE TABLE IF NOT EXISTS `product_ai_analysis` (
    `id` BIGINT UNSIGNED PRIMARY KEY AUTO_INCREMENT COMMENT '分析ID',
    `analysis_id` VARCHAR(64) NOT NULL UNIQUE COMMENT '分析唯一标识',
    `product_id` BIGINT UNSIGNED NOT NULL COMMENT '商品ID',
    `user_id` BIGINT UNSIGNED COMMENT '用户ID',
    `query_id` VARCHAR(64) COMMENT '关联的搜索ID',
    `budget` DECIMAL(10,2) COMMENT '用户预算',
    `ligou_value` INT UNSIGNED COMMENT '理购值（0-100）',
    `ligou_level` VARCHAR(20) COMMENT '理购等级',
    `score_breakdown` JSON COMMENT '评分明细',
    `evidence_confidence` DECIMAL(3,2) COMMENT '证据置信度（0-1）',
    `summary` TEXT COMMENT 'AI生成的分析摘要',
    `risks` JSON COMMENT '风险提示列表',
    `alternatives` JSON COMMENT '替代建议',
    `model` VARCHAR(50) COMMENT '使用的模型',
    `prompt_version` VARCHAR(64) COMMENT 'Prompt版本',
    `scoring_version` VARCHAR(64) COMMENT '评分规则版本',
    `created_at` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    FOREIGN KEY (`product_id`) REFERENCES `product`(`id`) ON DELETE CASCADE,
    FOREIGN KEY (`user_id`) REFERENCES `user`(`id`) ON DELETE SET NULL,
    INDEX `idx_product` (`product_id`),
    INDEX `idx_user` (`user_id`),
    INDEX `idx_created_at` (`created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='商品AI分析表';

-- -----------------------------------------------------
-- 9. 商品向量索引状态表
-- -----------------------------------------------------
CREATE TABLE IF NOT EXISTS `product_index_state` (
    `product_id` BIGINT UNSIGNED PRIMARY KEY COMMENT '商品ID',
    `content_hash` VARCHAR(64) NOT NULL COMMENT '语义内容哈希',
    `index_version` VARCHAR(20) NOT NULL COMMENT '索引版本',
    `embedding_model` VARCHAR(50) NOT NULL COMMENT 'Embedding模型',
    `indexed_at` DATETIME NOT NULL COMMENT '索引时间',
    `status` TINYINT NOT NULL DEFAULT 1 COMMENT '状态: 0失败, 1成功',
    `error_message` TEXT COMMENT '错误信息',
    FOREIGN KEY (`product_id`) REFERENCES `product`(`id`) ON DELETE CASCADE,
    INDEX `idx_index_version` (`index_version`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='商品向量索引状态表';

-- -----------------------------------------------------
-- 10. VIP 资格表
-- -----------------------------------------------------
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

-- -----------------------------------------------------
-- 11. 商品分析追问会话
-- -----------------------------------------------------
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

-- -----------------------------------------------------
-- 12. 商品分析追问消息
-- -----------------------------------------------------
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
