# 理购(LeeGo)数据库 ER 图

## 实体关系图 (Mermaid)

```mermaid
erDiagram
    %% 用户中心模块
    USER {
        BIGINT id PK "用户ID"
        VARCHAR username UK "用户名"
        VARCHAR phone UK "手机号"
        VARCHAR email UK "邮箱"
        VARCHAR password_hash "加密密码"
        TINYINT gender "性别: 0未知, 1男, 2女"
        VARCHAR avatar_url "头像链接"
        TINYINT role "角色: 0普通用户, 1管理员"
        TINYINT status "账户状态: 0禁用, 1正常"
        DATETIME created_at "创建时间"
        DATETIME updated_at "更新时间"
    }

    %% 商品核心模块
    PRODUCT {
        BIGINT id PK "商品ID"
        VARCHAR product_code UK "内部唯一编码"
        VARCHAR name "商品名称"
        VARCHAR shop_name "店铺名称"
        VARCHAR main_image "主图URL"
        VARCHAR category "一级分类"
        VARCHAR sub_category "二级分类"
        VARCHAR brand "品牌"
        TEXT description "商品详情描述"
        JSON specification "规格与AI分析结果"
        INT search_count "被搜次数"
        DATETIME created_at "创建时间"
        DATETIME updated_at "更新时间"
    }

    %% 平台模块
    PLATFORM {
        TINYINT id PK "平台ID"
        VARCHAR name "平台名称"
        VARCHAR logo_url "平台Logo"
        VARCHAR base_url "平台域名"
        TINYINT is_active "是否启用"
    }

    %% 平台价格表
    PLATFORM_PRICE {
        BIGINT id PK "主键ID"
        BIGINT product_id FK "关联商品ID"
        TINYINT platform_id FK "关联平台ID"
        DECIMAL price "当前售价"
        DECIMAL original_price "原价/划线价"
        INT sales "销量"
        VARCHAR product_url "商品详情页链接"
        JSON coupon_info "优惠券信息"
        TINYINT is_available "是否在售"
        DATETIME updated_at "更新时间"
    }

    %% 价格历史表
    PRICE_HISTORY {
        BIGINT id PK "主键ID"
        BIGINT product_id FK "关联商品ID"
        TINYINT platform_id FK "关联平台ID"
        DATE price_date "价格日期"
        DECIMAL price "当日价格"
        DATETIME created_at "记录入库时间"
    }

    %% 用户搜索记录
    USER_SEARCH_RECORD {
        BIGINT id PK "主键ID"
        BIGINT user_id FK "用户ID"
        VARCHAR keyword "搜索关键词"
        JSON result_product_ids "返回的商品ID列表"
        DATETIME created_at "创建时间"
    }

    %% 用户收藏表
    USER_FAVORITE {
        BIGINT id PK "收藏记录ID"
        BIGINT user_id FK "用户ID"
        BIGINT product_id "商品ID(哈希生成)"
        VARCHAR product_name "商品名称快照"
        VARCHAR product_image "商品图片URL快照"
        DECIMAL product_price "商品价格快照"
        JSON product_platforms "各平台价格信息"
        DATETIME created_at "收藏时间"
    }

    %% 用户反馈表
    USER_FEEDBACK {
        BIGINT id PK "主键ID"
        BIGINT user_id FK "用户ID"
        BIGINT product_id FK "商品ID(可为空)"
        TINYINT feedback_type "反馈类型"
        TEXT content "反馈内容"
        TINYINT status "处理状态: 0待审核, 1已采纳, 2已拒绝"
        DATETIME created_at "创建时间"
    }

    %% 商品AI分析表
    PRODUCT_AI_ANALYSIS {
        BIGINT id PK "主键ID"
        BIGINT product_id FK "商品ID"
        TEXT question "用户问题"
        JSON result "AI分析结果JSON"
        DATETIME created_at "创建时间"
        DATETIME updated_at "更新时间"
    }

    %% 关系定义
    USER ||--o{ USER_SEARCH_RECORD : "搜索"
    USER ||--o{ USER_FAVORITE : "收藏"
    USER ||--o{ USER_FEEDBACK : "反馈"
    
    PRODUCT ||--o{ PLATFORM_PRICE : "拥有"
    PRODUCT ||--o{ PRICE_HISTORY : "价格历史"
    PRODUCT ||--o{ USER_FAVORITE : "被收藏"
    PRODUCT ||--o{ USER_FEEDBACK : "收到反馈"
    PRODUCT ||--o{ PRODUCT_AI_ANALYSIS : "AI分析"
    
    PLATFORM ||--o{ PLATFORM_PRICE : "平台价格"
    PLATFORM ||--o{ PRICE_HISTORY : "价格历史"
    
    PLATFORM_PRICE }o--|| PRODUCT : "属于"
    PLATFORM_PRICE }o--|| PLATFORM : "属于"
    
    PRICE_HISTORY }o--|| PRODUCT : "属于"
    PRICE_HISTORY }o--|| PLATFORM : "属于"
    
    USER_FAVORITE }o--|| USER : "属于"
    
    USER_FEEDBACK }o--|| USER : "属于"
    USER_FEEDBACK }o--o| PRODUCT : "关联(可选)"
    
    PRODUCT_AI_ANALYSIS }o--|| PRODUCT : "属于"
```

## 表关系说明

### 1. 用户中心模块
- **user**: 用户基础信息表
  - 主键: `id`
  - 唯一索引: `username`, `phone`, `email`

### 2. 商品核心模块
- **product**: 商品基础信息表
  - 主键: `id`
  - 唯一索引: `product_code`
  - 全文索引: `name`, `brand`

### 3. 平台与价格模块
- **platform**: 电商平台信息表
  - 主键: `id`
  
- **platform_price**: 商品在各平台的价格表
  - 主键: `id`
  - 外键: `product_id` → `product.id` (CASCADE删除)
  - 外键: `platform_id` → `platform.id`
  - 联合唯一索引: `(product_id, platform_id)`

- **price_history**: 价格历史记录表
  - 主键: `id`
  - 外键: `product_id` → `product.id`
  - 外键: `platform_id` → `platform.id`
  - 联合唯一索引: `(product_id, platform_id, price_date)`

### 4. 用户行为模块
- **user_search_record**: 用户搜索记录表
  - 主键: `id`
  - 外键: `user_id` → `user.id`
  - 索引: `user_id`, `keyword`

- **user_favorite**: 用户收藏表（商品快照模式）
  - 主键: `id`
  - 外键: `user_id` → `user.id` (CASCADE删除)
  - 联合唯一索引: `(user_id, product_id)`
  - 注意: `product_id` 为哈希生成的值，用于RAG检索

- **user_feedback**: 用户反馈表
  - 主键: `id`
  - 外键: `user_id` → `user.id`
  - 外键: `product_id` → `product.id` (SET NULL删除，可为空表示通用反馈)
  - 索引: `user_id`, `product_id`, `status`

### 5. AI分析模块
- **product_ai_analysis**: 商品AI分析结果表
  - 主键: `id`
  - 外键: `product_id` → `product.id` (逻辑外键)
  - 索引: `product_id`

## 关键设计说明

1. **级联删除策略**
   - 用户删除时，自动删除其搜索记录和收藏记录
   - 商品删除时，自动删除其平台价格记录
   - 商品删除时，反馈记录的 `product_id` 设为 NULL

2. **数据快照设计**
   - `user_favorite` 采用商品快照模式，存储商品名称、图片、价格等信息
   - 即使原商品信息变更或删除，收藏记录仍保留当时的信息

3. **灵活反馈机制**
   - `user_feedback` 的 `product_id` 可为空
   - 支持针对具体商品的反馈和通用反馈两种模式

4. **价格追踪**
   - `platform_price`: 存储当前最新价格
   - `price_history`: 存储历史价格走势，支持价格趋势分析

5. **性能优化**
   - 关键字段添加索引（用户ID、商品ID、平台ID等）
   - 商品表使用全文索引支持名称和品牌搜索
   - 联合唯一索引防止重复数据
