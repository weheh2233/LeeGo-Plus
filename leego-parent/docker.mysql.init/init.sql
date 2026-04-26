-- -----------------------------------------------------
-- 2.1 用户中心模块
-- -----------------------------------------------------
CREATE TABLE `user` (
                        `id` BIGINT UNSIGNED PRIMARY KEY AUTO_INCREMENT COMMENT '用户ID',
                        `username` VARCHAR(50) NOT NULL UNIQUE COMMENT '用户名',
                        `phone` VARCHAR(20) UNIQUE COMMENT '手机号',
                        `email` VARCHAR(100) UNIQUE COMMENT '邮箱',
                        `password_hash` VARCHAR(255) NOT NULL COMMENT '加密密码',
                        `gender` TINYINT NOT NULL DEFAULT 0 COMMENT '性别: 0未知, 1男, 2女',
                        `avatar_url` VARCHAR(500) COMMENT '头像链接',
                        `role` TINYINT NOT NULL DEFAULT 0 COMMENT '角色: 0普通用户, 1管理员',
                        `status` TINYINT NOT NULL DEFAULT 1 COMMENT '账户状态: 0禁用, 1正常',
                        `created_at` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
                        `updated_at` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
                        INDEX `idx_phone` (`phone`),
                        INDEX `idx_email` (`email`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户表';

-- -----------------------------------------------------
-- 2.2 商品核心模块
-- -----------------------------------------------------
CREATE TABLE `product` (
                           `id` BIGINT UNSIGNED PRIMARY KEY AUTO_INCREMENT COMMENT '商品ID',
                           `product_code` VARCHAR(64) NOT NULL COMMENT '内部唯一编码',
                           `name` VARCHAR(200) NOT NULL COMMENT '商品名称',
                           `shop_name` VARCHAR(50) NOT NULL COMMENT '店铺名称',
                           `main_image` VARCHAR(500) NOT NULL COMMENT '主图URL',
                           `category` VARCHAR(100) COMMENT '一级分类',
                           `sub_category` VARCHAR(100) COMMENT '二级分类',
                           `brand` VARCHAR(100) COMMENT '品牌',
                           `description` TEXT COMMENT '商品详情描述',
                           `specification` JSON COMMENT '规格与AI分析结果',
                           `search_count` INT NOT NULL DEFAULT 0 COMMENT '被搜次数',
                           `created_at` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
                           `updated_at` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
                           UNIQUE KEY `uk_code` (`product_code`),
                           FULLTEXT KEY `ft_name_brand` (`name`, `brand`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='商品表';

-- -----------------------------------------------------
-- 2.3 平台与价格模块
-- -----------------------------------------------------
CREATE TABLE `platform` (
                            `id` TINYINT UNSIGNED PRIMARY KEY COMMENT '平台ID',
                            `name` VARCHAR(50) NOT NULL COMMENT '平台名称',
                            `logo_url` VARCHAR(500) COMMENT '平台Logo',
                            `base_url` VARCHAR(200) COMMENT '平台域名',
                            `is_active` TINYINT NOT NULL DEFAULT 1 COMMENT '是否启用'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='电商平台表';

CREATE TABLE `platform_price` (
                                  `id` BIGINT UNSIGNED PRIMARY KEY AUTO_INCREMENT COMMENT '主键ID',
                                  `product_id` BIGINT UNSIGNED NOT NULL COMMENT '关联商品ID',
                                  `platform_id` TINYINT UNSIGNED NOT NULL COMMENT '关联平台ID',
                                  `price` DECIMAL(10,2) NOT NULL COMMENT '当前售价',
                                  `original_price` DECIMAL(10,2) COMMENT '原价/划线价',
                                  `sales` INT COMMENT '销量',
                                  `product_url` VARCHAR(500) NOT NULL COMMENT '商品详情页链接',
                                  `coupon_info` JSON COMMENT '优惠券信息',
                                  `is_available` TINYINT NOT NULL DEFAULT 1 COMMENT '是否在售',
                                  `updated_at` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
                                  FOREIGN KEY (`product_id`) REFERENCES `product`(`id`) ON DELETE CASCADE,
                                  FOREIGN KEY (`platform_id`) REFERENCES `platform`(`id`),
                                  UNIQUE KEY `uk_product_platform` (`product_id`, `platform_id`),
                                  INDEX `idx_platform` (`platform_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='平台价格表';

-- -----------------------------------------------------
-- 2.4 价格历史趋势模块（新增）
-- -----------------------------------------------------
CREATE TABLE `price_history` (
                                 `id` BIGINT UNSIGNED PRIMARY KEY AUTO_INCREMENT COMMENT '主键ID',
                                 `product_id` BIGINT UNSIGNED NOT NULL COMMENT '关联商品ID',
                                 `platform_id` TINYINT UNSIGNED NOT NULL COMMENT '关联平台ID',
                                 `price_date` DATE NOT NULL COMMENT '价格日期',
                                 `price` DECIMAL(10,2) NOT NULL COMMENT '当日价格',
                                 `created_at` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '记录入库时间',
                                 UNIQUE KEY `uk_product_platform_date` (`product_id`, `platform_id`, `price_date`),
                                 INDEX `idx_product_date` (`product_id`, `price_date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='价格历史表';



-- -----------------------------------------------------
-- 2.7 用户行为模块
-- -----------------------------------------------------
CREATE TABLE `user_search_record` (
                                      `id` BIGINT UNSIGNED PRIMARY KEY AUTO_INCREMENT COMMENT '主键ID',
                                      `user_id` BIGINT UNSIGNED COMMENT '用户ID',
                                      `keyword` VARCHAR(100) NOT NULL COMMENT '搜索关键词',
                                      `result_product_ids` JSON COMMENT '返回的商品ID列表',
                                      `created_at` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
                                      INDEX `idx_user` (`user_id`),
                                      INDEX `idx_keyword` (`keyword`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户搜索记录表';

CREATE TABLE `user_favorite` (
                                 `id` BIGINT UNSIGNED PRIMARY KEY AUTO_INCREMENT COMMENT '收藏记录ID',
                                 `user_id` BIGINT UNSIGNED NOT NULL COMMENT '用户ID',
                                 `product_id` BIGINT UNSIGNED NOT NULL COMMENT '商品ID（哈希生成，用于RAG检索）',
                                 `product_name` VARCHAR(200) NOT NULL COMMENT '商品名称快照',
                                 `product_image` VARCHAR(500) COMMENT '商品图片URL快照',
                                 `product_price` DECIMAL(10,2) COMMENT '商品价格快照（最低价）',
                                 `product_platforms` JSON COMMENT '商品在各平台的价格信息列表（JSON数组）',
                                 `created_at` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '收藏时间',
                                 FOREIGN KEY (`user_id`) REFERENCES `user`(`id`) ON DELETE CASCADE,
                                 INDEX `idx_user_id` (`user_id`),
                                 INDEX `idx_product_id` (`product_id`),
                                 UNIQUE KEY `uk_user_product` (`user_id`, `product_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户收藏表（商品快照模式）';

CREATE TABLE `user_feedback` (
                                 `id` BIGINT UNSIGNED PRIMARY KEY AUTO_INCREMENT COMMENT '主键ID',
                                 `user_id` BIGINT UNSIGNED COMMENT '用户ID',
                                 `product_id` BIGINT UNSIGNED COMMENT '商品ID（可为空，表示通用反馈）',
                                 `feedback_type` TINYINT NOT NULL COMMENT '反馈类型: 1误判智商税, 2漏报智商税, 3价格错误, 4推荐不相关',
                                 `content` TEXT COMMENT '反馈内容',
                                 `status` TINYINT DEFAULT 0 COMMENT '处理状态: 0待审核, 1已采纳, 2已拒绝',
                                 `created_at` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
                                 FOREIGN KEY (`product_id`) REFERENCES `product`(`id`) ON DELETE SET NULL,
                                 INDEX `idx_user` (`user_id`),
                                 INDEX `idx_product_id` (`product_id`),
                                 INDEX `idx_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户反馈表';

-- -----------------------------------------------------
-- 商品AI分析模块，ai分析表
-- -----------------------------------------------------
CREATE TABLE `product_ai_analysis` (
                                       `id` BIGINT UNSIGNED PRIMARY KEY AUTO_INCREMENT COMMENT '主键ID',
                                       `product_id` BIGINT UNSIGNED NOT NULL COMMENT '商品ID（逻辑外键）',
                                       `question` TEXT NOT NULL COMMENT '用户问题',
                                       `result` JSON COMMENT 'AI分析结果JSON',
                                       `created_at` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
                                       `updated_at` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
                                       INDEX `idx_product_id` (`product_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='商品AI分析表';
