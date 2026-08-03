# 商品向量索引同步方案演进

## 概述

商品数据是向量检索的事实源，当商品信息变化时，需要同步更新向量索引。本文档描述三种方案的演进路径，从简单到复杂，从演示到生产。

---

## 方案对比总览

| 方案 | 实时性 | 可靠性 | 复杂度 | 适用场景 | 实施阶段 |
|------|--------|--------|--------|----------|----------|
| **启动时幂等同步** | ⚠️ 启动时 | ✅ 简单可靠 | ✅ 最低 | 演示、静态数据 | ✅ **当前** |
| **Outbox + MQ** | ✅ 5秒延迟 | ✅✅ 事务保证 | ⚠️ 中等 | 生产环境 | 🔄 **第二阶段** |
| **Kafka CDC** | ✅✅ 实时 | ✅✅ 高可用 | ⚠️⚠️ 最高 | 大规模生产 | 📋 **远期规划** |

---

## 方案1：启动时幂等同步（当前方案）

### 设计原理

**核心思想**：应用启动时检查商品内容变化，只向量化新增或修改的商品。

**依赖表：**
```sql
-- 商品表（事实源）
CREATE TABLE product (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    name VARCHAR(200) NOT NULL,
    brand VARCHAR(100),
    description TEXT,
    updated_at DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
);

-- 索引状态表（追踪向量化状态）
CREATE TABLE product_index_state (
    product_id BIGINT PRIMARY KEY,
    content_hash VARCHAR(64) NOT NULL COMMENT '商品内容哈希',
    index_version VARCHAR(20) NOT NULL COMMENT '索引版本',
    embedding_model VARCHAR(50) NOT NULL COMMENT 'Embedding模型',
    indexed_at DATETIME NOT NULL COMMENT '索引时间',
    status TINYINT NOT NULL DEFAULT 1 COMMENT '状态: 0失败, 1成功',
    error_message TEXT COMMENT '错误信息',
    FOREIGN KEY (product_id) REFERENCES product(id) ON DELETE CASCADE
);
```

### 同步流程

```java
@Component
public class ProductIndexSyncService {
    
    @PostConstruct
    public void syncOnStartup() {
        log.info("开始商品向量索引同步检查");
        
        // 1. 查询所有商品及其索引状态
        List<Product> needSync = findProductsNeedReindex();
        
        if (needSync.isEmpty()) {
            log.info("所有商品索引已是最新，跳过同步");
            return;
        }
        
        log.info("发现 {} 个商品需要重新索引", needSync.size());
        
        // 2. 逐个向量化
        for (Product product : needSync) {
            try {
                // 聚合商品信息为检索文本
                String searchableText = buildSearchableText(product);
                
                // 计算内容哈希
                String contentHash = DigestUtils.md5Hex(searchableText);
                
                // 调用 Embedding API
                List<Double> embedding = embeddingService.embed(searchableText);
                
                // 创建向量文档
                Document doc = Document.builder()
                    .id(String.valueOf(product.getId()))
                    .content(searchableText)
                    .metadata("productId", product.getId())
                    .metadata("brand", product.getBrand())
                    .metadata("category", product.getCategory())
                    .build();
                
                // 写入 Redis Vector Store
                vectorStore.add(List.of(doc));
                
                // 更新索引状态（成功）
                productIndexStateMapper.upsert(ProductIndexState.builder()
                    .productId(product.getId())
                    .contentHash(contentHash)
                    .indexVersion(INDEX_VERSION)
                    .embeddingModel(EMBEDDING_MODEL)
                    .indexedAt(LocalDateTime.now())
                    .status(1)
                    .build());
                
                log.info("商品索引成功: productId={}, name={}", 
                    product.getId(), product.getName());
                    
            } catch (Exception e) {
                log.error("商品索引失败: productId={}", product.getId(), e);
                
                // 记录失败状态
                productIndexStateMapper.upsert(ProductIndexState.builder()
                    .productId(product.getId())
                    .status(0)
                    .errorMessage(e.getMessage())
                    .build());
            }
        }
        
        log.info("商品向量索引同步完成");
    }
    
    /**
     * 查找需要重新索引的商品
     * - 新增商品（index_state 中不存在）
     * - 内容变化的商品（contentHash 不匹配）
     * - 索引失败的商品（status = 0）
     * - 索引版本过期的商品
     */
    private List<Product> findProductsNeedReindex() {
        return productMapper.selectNeedReindex(INDEX_VERSION, EMBEDDING_MODEL);
    }
    
    private String buildSearchableText(Product p) {
        return String.format(
            "商品名称: %s\n品牌: %s\n分类: %s\n商品描述: %s\n规格: %s",
            p.getName(),
            p.getBrand(),
            p.getCategory(),
            p.getDescription(),
            p.getSpecification()
        );
    }
}
```

### 查询需要同步的商品（Mapper）

```xml
<!-- ProductMapper.xml -->
<select id="selectNeedReindex" resultType="Product">
    SELECT p.*
    FROM product p
    LEFT JOIN product_index_state s ON p.id = s.product_id
    WHERE s.product_id IS NULL  -- 新增商品
       OR s.status = 0          -- 索引失败
       OR s.index_version != #{indexVersion}  -- 版本过期
       OR s.embedding_model != #{embeddingModel}  -- 模型变更
       OR MD5(CONCAT(
           COALESCE(p.name, ''),
           COALESCE(p.brand, ''),
           COALESCE(p.description, ''),
           COALESCE(p.specification, '')
       )) != s.content_hash  -- 内容变化
</select>
```

### 优点 ✅

1. **实现简单**：一个 `@PostConstruct` 方法完成
2. **无侵入性**：不修改商品 CRUD 逻辑
3. **幂等性好**：多次启动不会重复处理
4. **可追溯**：完整的索引历史记录
5. **易于调试**：启动日志清晰展示同步过程

### 缺点 ⚠️

1. **不是实时**：商品修改后，需等待应用重启
2. **启动延迟**：首次启动需处理所有商品（~7.5秒/75商品）
3. **不适合高频更新**：商品每天更新 >10次时体验下降

### 适用场景

- ✅ 演示系统（当前阶段）
- ✅ 静态商品数据
- ✅ 商品更新频率 < 10次/天
- ✅ 可容忍启动时同步延迟

---

## 方案2：Outbox + 定时任务 + RabbitMQ（推荐生产方案）

### 设计原理

**核心思想**：利用 Outbox 模式保证事务一致性，通过消息队列解耦业务和索引同步。

**新增表：**
```sql
-- Outbox 事务表（与商品修改在同一事务中写入）
CREATE TABLE product_index_outbox (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    product_id BIGINT NOT NULL COMMENT '商品ID',
    event_type VARCHAR(20) NOT NULL COMMENT '事件类型: CREATED, UPDATED, DELETED',
    event_data JSON COMMENT '事件数据（可选）',
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING' COMMENT '状态: PENDING, PROCESSING, DONE, FAILED',
    retry_count INT NOT NULL DEFAULT 0 COMMENT '重试次数',
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    processed_at DATETIME COMMENT '处理完成时间',
    error_message TEXT COMMENT '错误信息',
    INDEX idx_status_created (status, created_at),
    INDEX idx_product_id (product_id)
) ENGINE=InnoDB COMMENT='商品索引同步事务表';
```

### 完整流程

```
┌────────────────────────────────────────────────────┐
│ 1. 商品修改（业务事务）                              │
├────────────────────────────────────────────────────┤
│  @Transactional                                    │
│  updateProduct(product) {                          │
│      productMapper.update(product);       ←─ 业务   │
│      outboxMapper.insert(event);          ←─ Outbox│
│  } // 同一事务，要么都成功，要么都失败                │
└────────────────────────────────────────────────────┘
                        ↓
┌────────────────────────────────────────────────────┐
│ 2. 定时任务扫描 Outbox（每5秒）                      │
├────────────────────────────────────────────────────┤
│  @Scheduled(fixedDelay = 5000)                     │
│  processOutbox() {                                 │
│      pending = selectPending(limit=100);           │
│      for (msg : pending) {                         │
│          rabbitTemplate.send(queue, msg);          │
│          updateStatus(msg.id, DONE);               │
│      }                                             │
│  }                                                 │
└────────────────────────────────────────────────────┘
                        ↓
┌────────────────────────────────────────────────────┐
│ 3. RabbitMQ 消息队列                                │
├────────────────────────────────────────────────────┤
│  Exchange: product.index                           │
│  Queue: product.index.queue                        │
│  Routing Key: product.index.event                  │
└────────────────────────────────────────────────────┘
                        ↓
┌────────────────────────────────────────────────────┐
│ 4. Worker 消费消息                                  │
├────────────────────────────────────────────────────┤
│  @RabbitListener(queues = "product.index.queue")   │
│  handleIndexEvent(event) {                         │
│      product = productMapper.selectById(id);       │
│      embedding = embeddingService.embed(product);  │
│      vectorStore.add(document);                    │
│      indexStateMapper.upsert(state);               │
│  }                                                 │
└────────────────────────────────────────────────────┘
                        ↓
┌────────────────────────────────────────────────────┐
│ 5. 更新索引状态                                      │
├────────────────────────────────────────────────────┤
│  product_index_state 表记录最新索引状态               │
│  Redis Vector Store 包含最新向量                     │
└────────────────────────────────────────────────────┘
```

### 代码实现

#### 1. 商品修改时写入 Outbox

```java
@Service
public class ProductService {
    
    @Autowired
    private ProductMapper productMapper;
    
    @Autowired
    private ProductIndexOutboxMapper outboxMapper;
    
    /**
     * 更新商品（保证事务一致性）
     */
    @Transactional(rollbackFor = Exception.class)
    public void updateProduct(Product product) {
        // 1. 更新商品
        productMapper.updateById(product);
        
        // 2. 写入 Outbox（同一事务）
        ProductIndexOutbox event = ProductIndexOutbox.builder()
            .productId(product.getId())
            .eventType("UPDATED")
            .status("PENDING")
            .retryCount(0)
            .build();
        
        outboxMapper.insert(event);
        
        log.info("商品更新并写入Outbox: productId={}", product.getId());
    }
    
    /**
     * 批量导入商品
     */
    @Transactional(rollbackFor = Exception.class)
    public void batchImportProducts(List<Product> products) {
        // 1. 批量插入商品
        productMapper.batchInsert(products);
        
        // 2. 批量写入 Outbox
        List<ProductIndexOutbox> events = products.stream()
            .map(p -> ProductIndexOutbox.builder()
                .productId(p.getId())
                .eventType("CREATED")
                .status("PENDING")
                .build())
            .collect(Collectors.toList());
        
        outboxMapper.batchInsert(events);
        
        log.info("批量导入 {} 个商品并写入Outbox", products.size());
    }
}
```

#### 2. 定时任务扫描 Outbox

```java
@Component
public class ProductIndexOutboxScheduler {
    
    @Autowired
    private ProductIndexOutboxMapper outboxMapper;
    
    @Autowired
    private RabbitTemplate rabbitTemplate;
    
    private static final int BATCH_SIZE = 100;
    private static final int MAX_RETRY = 3;
    
    /**
     * 定时扫描 Outbox 并发送到 RabbitMQ
     * 每5秒执行一次
     */
    @Scheduled(fixedDelay = 5000)
    public void processOutbox() {
        try {
            // 1. 查询待处理消息（批量）
            List<ProductIndexOutbox> pending = outboxMapper.selectPending(BATCH_SIZE);
            
            if (pending.isEmpty()) {
                return;
            }
            
            log.info("发现 {} 条待处理的索引事件", pending.size());
            
            // 2. 逐条发送到 RabbitMQ
            for (ProductIndexOutbox msg : pending) {
                try {
                    // 标记为处理中
                    outboxMapper.updateStatus(msg.getId(), "PROCESSING");
                    
                    // 发送消息
                    rabbitTemplate.convertAndSend(
                        "product.index.exchange",
                        "product.index.event",
                        msg
                    );
                    
                    // 标记为已完成
                    outboxMapper.updateStatus(msg.getId(), "DONE");
                    outboxMapper.updateProcessedAt(msg.getId(), LocalDateTime.now());
                    
                    log.debug("索引事件已发送: outboxId={}, productId={}", 
                        msg.getId(), msg.getProductId());
                        
                } catch (Exception e) {
                    log.error("发送索引事件失败: outboxId={}", msg.getId(), e);
                    
                    // 增加重试次数
                    int newRetryCount = msg.getRetryCount() + 1;
                    
                    if (newRetryCount >= MAX_RETRY) {
                        // 超过最大重试次数，标记为失败
                        outboxMapper.updateStatus(msg.getId(), "FAILED");
                        outboxMapper.updateErrorMessage(msg.getId(), e.getMessage());
                        log.error("索引事件超过最大重试次数，标记为失败: outboxId={}", msg.getId());
                    } else {
                        // 重置为 PENDING，等待下次重试
                        outboxMapper.updateStatus(msg.getId(), "PENDING");
                        outboxMapper.incrementRetryCount(msg.getId());
                    }
                }
            }
            
        } catch (Exception e) {
            log.error("处理 Outbox 失败", e);
        }
    }
    
    /**
     * 清理已完成的旧消息（每天凌晨执行）
     */
    @Scheduled(cron = "0 0 2 * * ?")
    public void cleanupOldMessages() {
        LocalDateTime cutoff = LocalDateTime.now().minusDays(7);
        int deleted = outboxMapper.deleteOldDoneMessages(cutoff);
        log.info("清理 7 天前的 Outbox 消息: {} 条", deleted);
    }
}
```

#### 3. RabbitMQ 配置

```java
@Configuration
public class RabbitMQConfig {
    
    public static final String EXCHANGE = "product.index.exchange";
    public static final String QUEUE = "product.index.queue";
    public static final String ROUTING_KEY = "product.index.event";
    
    @Bean
    public DirectExchange productIndexExchange() {
        return new DirectExchange(EXCHANGE, true, false);
    }
    
    @Bean
    public Queue productIndexQueue() {
        return QueueBuilder.durable(QUEUE)
            .withArgument("x-max-length", 10000)  // 队列最大长度
            .withArgument("x-message-ttl", 3600000)  // 消息TTL 1小时
            .build();
    }
    
    @Bean
    public Binding productIndexBinding() {
        return BindingBuilder
            .bind(productIndexQueue())
            .to(productIndexExchange())
            .with(ROUTING_KEY);
    }
}
```

#### 4. Worker 消费消息

```java
@Component
public class ProductIndexWorker {
    
    @Autowired
    private ProductMapper productMapper;
    
    @Autowired
    private EmbeddingService embeddingService;
    
    @Autowired
    private VectorStore vectorStore;
    
    @Autowired
    private ProductIndexStateMapper indexStateMapper;
    
    private static final String INDEX_VERSION = "v2";
    private static final String EMBEDDING_MODEL = "text-embedding-v4";
    
    /**
     * 消费索引事件
     */
    @RabbitListener(queues = RabbitMQConfig.QUEUE, concurrency = "3-5")
    public void handleIndexEvent(ProductIndexOutbox event) {
        Long productId = event.getProductId();
        
        try {
            log.info("开始处理索引事件: productId={}, eventType={}", 
                productId, event.getEventType());
            
            if ("DELETED".equals(event.getEventType())) {
                // 删除向量
                vectorStore.delete(List.of(String.valueOf(productId)));
                indexStateMapper.deleteByProductId(productId);
                log.info("商品向量已删除: productId={}", productId);
                return;
            }
            
            // 查询商品信息
            Product product = productMapper.selectById(productId);
            if (product == null) {
                log.warn("商品不存在，跳过索引: productId={}", productId);
                return;
            }
            
            // 构建检索文本
            String searchableText = buildSearchableText(product);
            String contentHash = DigestUtils.md5Hex(searchableText);
            
            // 调用 Embedding
            List<Double> embedding = embeddingService.embed(searchableText);
            
            // 创建文档
            Document doc = Document.builder()
                .id(String.valueOf(productId))
                .content(searchableText)
                .metadata("productId", productId)
                .metadata("brand", product.getBrand())
                .metadata("category", product.getCategory())
                .build();
            
            // 写入向量存储
            vectorStore.add(List.of(doc));
            
            // 更新索引状态
            ProductIndexState state = ProductIndexState.builder()
                .productId(productId)
                .contentHash(contentHash)
                .indexVersion(INDEX_VERSION)
                .embeddingModel(EMBEDDING_MODEL)
                .indexedAt(LocalDateTime.now())
                .status(1)
                .build();
            
            indexStateMapper.upsert(state);
            
            log.info("商品索引完成: productId={}, name={}", productId, product.getName());
            
        } catch (Exception e) {
            log.error("处理索引事件失败: productId={}", productId, e);
            
            // 记录失败状态
            ProductIndexState state = ProductIndexState.builder()
                .productId(productId)
                .status(0)
                .errorMessage(e.getMessage())
                .build();
            
            indexStateMapper.upsert(state);
            
            // 抛出异常，触发 RabbitMQ 重试
            throw new RuntimeException("索引失败: " + e.getMessage(), e);
        }
    }
    
    private String buildSearchableText(Product p) {
        return String.format(
            "商品名称: %s\n品牌: %s\n分类: %s\n商品描述: %s",
            p.getName(),
            p.getBrand(),
            p.getCategory(),
            p.getDescription()
        );
    }
}
```

### 优点 ✅

1. **事务一致性**：Outbox 与商品修改在同一事务，要么都成功
2. **消息不丢失**：Outbox 持久化在数据库，RabbitMQ 宕机也不影响
3. **可靠性高**：失败自动重试，超过次数标记为 FAILED
4. **实时性好**：5秒延迟可接受
5. **可监控**：Outbox 表可查询待处理/失败消息
6. **削峰填谷**：批量导入时不会打爆 MQ
7. **水平扩展**：可启动多个 Worker 并发消费

### 缺点 ⚠️

1. **复杂度增加**：需要 RabbitMQ、定时任务、Worker
2. **运维成本**：需要监控 MQ、Outbox 积压
3. **延迟存在**：不是真正的实时（5秒延迟）

### 适用场景

- ✅ 生产环境（推荐）
- ✅ 商品更新频率 > 10次/天
- ✅ 需要事务一致性保证
- ✅ 可容忍5秒延迟

---

## 方案3：Kafka CDC（大规模生产方案）

### 设计原理

**核心思想**：通过 Debezium 监听 MySQL binlog，自动捕获商品变更事件并发送到 Kafka，实现真正的实时同步。

### 架构图

```
┌─────────────┐
│   MySQL     │
│  (binlog)   │
└──────┬──────┘
       │
       ↓ 监听
┌─────────────┐
│  Debezium   │
│   Connector │
└──────┬──────┘
       │
       ↓ 发送
┌─────────────┐
│   Kafka     │
│   Topic:    │
│ product.cdc │
└──────┬──────┘
       │
       ↓ 消费
┌─────────────┐
│   Worker    │
│  (向量化)   │
└──────┬──────┘
       │
       ↓
┌─────────────┐
│Redis Vector │
│   Store     │
└─────────────┘
```

### 优点 ✅

1. **真正实时**：毫秒级延迟
2. **零侵入**：不修改任何业务代码
3. **高吞吐**：Kafka 支持海量消息
4. **可回放**：Kafka 保留历史消息

### 缺点 ⚠️

1. **复杂度最高**：需要 Debezium、Kafka、Zookeeper
2. **运维成本高**：需要专业团队
3. **binlog 依赖**：MySQL 必须开启 binlog

### 适用场景

- ✅ 日均商品更新 > 10000次
- ✅ 需要毫秒级实时性
- ✅ 有专业运维团队

---

## 实施路线图

```
阶段0（当前）
├─ 方案1：启动时幂等同步
├─ 数据量：75 条静态商品
└─ 同步耗时：7.5秒

       ↓ 有管理后台后

阶段1（3-6个月）
├─ 方案2：Outbox + RabbitMQ
├─ 数据量：< 10000 条
├─ 更新频率：< 1000次/天
└─ 延迟：5秒

       ↓ 用户增长后

阶段2（1年+）
├─ 方案3：Kafka CDC
├─ 数据量：> 100000 条
├─ 更新频率：> 10000次/天
└─ 延迟：毫秒级
```

---

## 总结与建议

| 你的需求 | 推荐方案 |
|---------|---------|
| 演示项目 | 方案1（启动同步）|
| MVP 上线 | 方案1 + 定时任务 |
| 生产环境 | 方案2（Outbox + MQ）✨ |
| 大规模高并发 | 方案3（Kafka CDC）|

### 关键原则

1. **不要过早优化**：从简单方案开始
2. **按需演进**：根据实际压力升级
3. **保持可追溯**：每个方案都保留 `product_index_state` 表
4. **事务优先**：生产环境必须用 Outbox 保证一致性

---

## 附录：监控指标

### 方案1 监控

```sql
-- 查看索引状态分布
SELECT status, COUNT(*) FROM product_index_state GROUP BY status;

-- 查看失败的商品
SELECT * FROM product_index_state WHERE status = 0;

-- 查看索引版本分布
SELECT index_version, COUNT(*) FROM product_index_state GROUP BY index_version;
```

### 方案2 监控

```sql
-- 查看 Outbox 积压
SELECT status, COUNT(*) FROM product_index_outbox GROUP BY status;

-- 查看失败的事件
SELECT * FROM product_index_outbox WHERE status = 'FAILED';

-- 查看平均处理时长
SELECT AVG(TIMESTAMPDIFF(SECOND, created_at, processed_at)) AS avg_seconds
FROM product_index_outbox
WHERE status = 'DONE' AND processed_at IS NOT NULL;

-- 查看重试次数分布
SELECT retry_count, COUNT(*) FROM product_index_outbox GROUP BY retry_count;
```

### RabbitMQ 监控

- 队列深度（Queue Depth）
- 消费速率（Consumer Rate）
- 消息积压（Unacked Messages）
- 错误率（Nack Rate）

---

**文档版本**：v1.0  
**最后更新**：2026-07-31  
**作者**：LeeGo 技术团队
