-- Expand search history version columns for longer index/ranker identifiers.
ALTER TABLE `user_search_record`
    MODIFY COLUMN `index_version` VARCHAR(64) COMMENT '检索索引版本',
    MODIFY COLUMN `ranker_version` VARCHAR(64) COMMENT '业务重排版本';
