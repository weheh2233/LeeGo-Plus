-- 为 user_favorite 表添加 product_platforms 字段
-- 用于存储商品在各平台的价格信息（JSON格式）

ALTER TABLE `user_favorite` 
ADD COLUMN `product_platforms` JSON COMMENT '商品在各平台的价格信息列表（JSON数组）' 
AFTER `product_price`;

-- 说明：
-- product_platforms 字段存储格式示例：
-- [
--   {"platform": "京东", "shopName": "李宁京东官方旗舰店", "price": 1299.0},
--   {"platform": "天猫", "shopName": "李宁官方旗舰店", "price": 1199.0},
--   {"platform": "拼多多", "shopName": "李宁官方旗舰店", "price": 899.0}
-- ]
