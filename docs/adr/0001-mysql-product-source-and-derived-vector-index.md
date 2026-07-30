---
status: accepted
---

# MySQL 作为商品事实源，向量索引作为派生数据

商品、平台报价及其版本只由 MySQL 持有；goods.json 仅作为可选的一次性演示种子输入，运行时不再由 MySQL 生成中间 JSON。服务将每个商品聚合为一个 Spring AI Document，Redis Vector Store 只保存检索文本的向量及 productId、分类、品牌、索引版本等元数据。选择这一方案是为了消除 JSON、MySQL 与 Redis 三份数据互相漂移的问题，并使收藏、分析、缓存失效和索引重建都共享稳定商品 ID。

## Consequences

- 首次启动先将演示数据导入 MySQL，再进行幂等索引同步。
- 动态报价从 MySQL 回查，不因价格变化重复向量化全部商品。
- 当前采用启动幂等同步与受控手动重建；未来有真实商品写入链路时，再升级为 Outbox + worker 的最终一致同步。
- Redis 索引可以删除并从 MySQL 完整恢复，因此不承担事实数据备份职责。
