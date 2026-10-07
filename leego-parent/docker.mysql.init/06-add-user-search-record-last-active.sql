-- Track search-history activity separately from creation time.
ALTER TABLE `user_search_record`
    ADD COLUMN `last_active_at` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '最近活跃时间' AFTER `created_at`;

UPDATE `user_search_record`
SET `last_active_at` = COALESCE(`created_at`, `last_active_at`, NOW());

CREATE INDEX `idx_user_last_active`
    ON `user_search_record` (`user_id`, `last_active_at`);
