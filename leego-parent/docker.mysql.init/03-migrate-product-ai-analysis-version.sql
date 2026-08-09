-- Expand analysis version columns for prompt/scoring version identifiers.
ALTER TABLE `product_ai_analysis`
    MODIFY COLUMN `prompt_version` VARCHAR(64) COMMENT 'Prompt版本',
    MODIFY COLUMN `scoring_version` VARCHAR(64) COMMENT '评分规则版本';
