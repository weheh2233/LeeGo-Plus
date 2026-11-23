# LeeGo 改造进度追踪

> 更新时间：2026-10-24
> 用途：跨对话的任务状态追踪，每次对话开始前先读这个文档

---

## 一、P0 阶段完成情况

### ✓ 已完成（全部）

#### 安全与配置
- [x] 从 `application.yml` 和 `docker-compose.yml` 移除硬编码密钥，改用环境变量
- [x] `.env` 被 `.gitignore` 忽略，`.env.example` 只保留占位符
- [x] 新增 `application-dev.yml`（本地开发配置：MySQL 3308、Redis 6380）

#### 数据库与表结构
- [x] 重新设计表结构（9 张表），删除冗余字段
- [x] 75 条演示商品 + 300 条平台价格数据**已导入**(已删除,现在不导入)
- [x] Docker 容器启动验证通过（MySQL healthy，Redis healthy）

#### Entity / DTO / VO / Mapper
- [x] 补齐所有 Entity 字段
- [x] 补齐所有 Mapper 方法（selectBatchIds、fullTextSearch 等）
- [x] UserSearchRecord Entity 补 5 字段（queryId、budget、resultCount、indexVersion、rankerVersion）

---

## 二、P1 阶段完成情况

### ✓ 已完成

#### Record 补齐（关键！）
- [x] `AISearchResult` 补 `queryId` 字段
- [x] `ProductInfo` 补 `productId`、`matchReasons` 字段
- [x] `ProductInfo.PlatformInfo` 补 `updatedAt` 字段

#### SearchRequest API 修复（Spring AI 1.1.4）
- [x] 改从 `SearchRequest.query()` 链式写法 → `SearchRequest.builder()` 方式
- [x] 改 `withTopK()` → `topK()`、`withSimilarityThreshold()` → `similarityThreshold()`

#### UserSearchRecord 表结构补齐
- [x] `01-init-schema.sql`：user_search_record 表加 3 列（query_id、index_version、ranker_version）
- [x] `UserSearchRecordMapper.xml`：resultMap 补 8 列，insert 补 9 参数
- [x] Entity 补 5 字段（同上）

#### ProductMapper 补充
- [x] 新增 `selectBatchIds()` 方法（批量查询，替代 selectAll 低效方案）

#### AIShopSearchServiceImpl 完整实现
- [x] 已完成第一版 P1 核心搜索链路：
  - 查询规范化（去 budget、性别）
  - 关键词召回（MySQL FULLTEXT topK=20）
  - 向量召回（Embedding + Redis topK=20）
  - RRF 融合（Reciprocal Rank Fusion）
  - 词法相关性过滤；无词法命中时按相对 RRF 分数过滤并按 pageSize 保底
  - 业务重排（RRF 相关性/预算/报价完整度/搜索热度）
  - 业务重排阶段从 MySQL 查询平台最低价，使用预算适配参与排序
  - 业务重排阶段查询可用平台报价数量，作为报价完整度因素
  - MySQL 回查（hydrateProducts）
  - 最终响应从 MySQL 回查平台报价快照
  - 搜索历史保存
- [x] 搜索阶段生成模型调用保持为 0
- [x] Redis 搜索候选缓存已实现（缓存 RRF 候选 ID 和分数；预算仍在业务重排阶段生效）
- [x] 候选缓存命中时跳过关键词/向量召回和 RRF，并记录 `RRF skipped` 日志
- [x] 向量召回候选详情、RRF 两路数量/交集数量和微秒耗时已加入日志
- [ ] 平台名称仍使用硬编码映射，待接入 `PlatformMapper`
- [ ] 平台最低价和报价数量当前按候选商品逐个查询，待优化为批量聚合查询
- [x] 真实 Redis Vector Store 与搜索接口端到端验收通过

#### 代码清理
- [x] 删除 `PlatformPriceInfoTypeHandler.java`（冗余，无实际用途）
- [x] 移除 `UserFavoriteMapper.xml` 中对 TypeHandler 的引用

#### Docker 环境
- [x] `docker compose down -v` + `docker compose up --build` 完成重启
- [x] 修改 docker-compose.yml：只导入 `01-init-schema.sql`（无商品数据）
- [x] 修复后端健康检查：改从 `/actuator/health/readiness` → `/`

### ⏳ 待完成

#### InitVectorDatabaseConfig 改造
- [x] 删除 `TextReader + TokenTextSplitter` 的 goods.json 运行时链路
- [x] 从 MySQL 按 productId 构建"一商品一 Document"
- [x] Document metadata 包含 productId、brand、category、indexVersion
- [x] 使用 `ProductIndexStateMapper` 查询需要重建的商品并做幂等状态更新
- [x] 成功写入 Vector Store 后再更新 `product_index_state`
- [x] 失败状态补齐非空字段，并增加失败状态写入保护
- [x] 使用稳定 Document ID，避免重建时无法定位商品文档
- [x] 语义文本、Java 内容哈希与 MySQL 重建判断统一为同一固定文本格式（已用 UTF-8 十六进制 SQL 验证，无需重建数为 0）
- [x] `SaaLLMConfig` 的 Redis Vector Store 索引名、前缀和 schema 开关改为读取配置
- [x] 首页聊天切换为 DeepSeek 官方 API；`SaaLLMConfig` 移除 Qwen 聊天 Bean，仅保留 DashScope Embedding 与 Redis Vector Store
- [x] 新增无记忆 A6API `gpt5.5` 分析客户端，深度分析业务逻辑与提示词暂不改动
- [x] Java 主代码编译通过（2026-08-06：`mvn -pl leego-server -am compile`）
- [x] 修复 OpenAI Starter 自动注册 EmbeddingModel 导致的启动二义性：Redis Vector Store 显式使用 DashScope Embedding
- [x] DashScope Embedding 单次请求限制为 10 条，索引初始化按批写入并按批更新成功/失败状态
- [x] 搜索服务显式使用 DashScope Embedding，避免 OpenAI Starter 自动 Bean 引发启动失败
- [x] 关闭 OpenAI Starter 未使用的自动模型配置，DeepSeek/A6 仅使用手工创建的 ChatClient
- [x] 根据 DashScope 实际接口限制，将 Embedding 批次调整为 10 条
- [x] Redis Vector Store 写入、重启幂等和商品变更重建验证（75 商品/75 文档；重启跳过；单商品变更仅重建 1 条）
- [x] 修复演示数据二次编码乱码：MySQL 商品/平台/店铺字段恢复 UTF-8，Redis 文档重建后中文内容与 metadata 验证正常
- [x] Redis Vector Store schema 补齐 `productId`（NUMERIC）、`brand/category/indexVersion`（TAG），并兼容旧索引幂等迁移
- [x] 向量召回阈值改为配置项 `leego.rag.vector-threshold`，默认 0.68
- [x] 单字中文关键词增加 `LIKE` 兜底，避免 MySQL ngram token size=2 导致“书”等查询无关键词结果
- [x] 无词法命中时增加相对 RRF 阈值过滤，默认 `leego.rag.rerank.no-lexical-relative-threshold=0.90`
- [x] 搜索接口验收通过：关键词召回、向量召回、RRF、MySQL 价格回查、Redis 不可用降级及恢复
- [x] 关键词召回扩展：MySQL FULLTEXT 从 `name/brand` 扩展到 `name/brand/category`，并增加仅作用于关键词路的中英文/业务同义词扩展

#### 搜索链路其他优化
- [x] 搜索候选缓存实现（规范化 query + index/retrieval version 生成 Key，Redis 异常按未命中降级）
- [ ] 平台名称从硬编码改为 PlatformMapper 查询

---

## 三、当前 Docker 环境状态

> 以下为 2026-08-06 的历史验证环境。当前 Docker Compose 默认端口为：前端 3000、后端 8080、MySQL 3307、Redis 6379、Elasticsearch 9200，详见 README。

### 历史验证环境（2026-08-06）
- 后端：`http://localhost:8081`
- MySQL：`localhost:3308`
- Redis：`localhost:6380`，容器 healthy，`PING=PONG`

### 数据库状态
- **MySQL**: 9 张业务表，已导入 75 条商品、4 个平台、300 条平台报价
  - user、product、platform、platform_price
  - user_search_record、user_favorite、user_feedback
  - product_ai_analysis、product_index_state
- **Redis**: `custom-index` 含 75 个文档，1024 维 COSINE；4 个 metadata 字段已入 schema，索引失败数为 0

### 应用启动状态
- **Backend**: 启动成功，搜索接口验收通过
- **Frontend**: 已检查；搜索页已接入分页「换一批」，搜索请求体已删除废弃的 `userId` / `gender` 字段

---

## 四、已知问题与技术债

### 非阻塞的已知问题
- [ ] `/` 根路径无处理器（正常，应用不需要）
- [ ] Actuator 端点未完全暴露（仅用于健康检查，已改为 `/`）
- [x] 搜索候选缓存序列化已实现；整页结果缓存按当前设计不实现

### 搜索链路验收结果
- [x] `iPhone`：同义词扩展后关键词 7、向量 20、RRF 候选 21，返回 3 个商品
- [x] `手机数码`：分类进入 FULLTEXT 后关键词 6、向量 20，返回 3 个商品
- [x] `跑步鞋`：规范化与同义词扩展后关键词 2、向量 20，返回 3 个商品
- [x] `苹果手机拍照`：关键词 0、向量 20，返回 3 个商品
- [x] MySQL 价格回查：每个商品返回 4 个平台报价；iPhone 最低价 9699
- [x] Redis 停止时：向量召回失败被隔离，关键词 1、向量 0，接口仍返回 HTTP 200 和 iPhone 商品
- [x] Redis 恢复并重启后端后：向量召回恢复为 20，Redis schema 已持久化

### 后续整洁度工作（P2/非阻塞）
- [x] 删除 `ProductVectorServiceImpl.java`（全注释）—— 文件已不存在
- [x] Mapper XML 中 typeHandler 引用完全清理 —— XML 中已无引用；遗留的 `com.leego.config.JsonTypeHandler` 类本身未被任何配置或映射使用，属死代码，可另行删除
- [ ] docker-compose.yml 移除 `version` 字段（已废弃）

---

## 五、P1 验收标准

| 检查项 | 状态 | 备注 |
|---|---|---|
| 编译通过 | ✓ | IDEA 中无错误 |
| Docker 容器全部健康 | ✓ | MySQL、Redis、后端健康检查已配置 |
| 表结构已更新 | ✓ | 9 张表，9 列用户搜索记录表 |
| AISearchServiceImpl 完整 | ✓ | 双路召回/RRF/候选过滤/业务重排/回查 |
| 搜索阶段生成模型调用 = 0 | ✓ | 已删除 qwen 调用 |
| 搜索历史能写入 | ✓ | MySQL 有 9 列表，Mapper SQL 完整 |
| **向量索引就绪** | ✓ | 75 条状态成功、75 Redis 文档、无索引失败；已验证重启幂等与单商品增量重建 |
| **商品数据导入** | ✓ | 已导入 75 条商品、4 个平台、300 条平台报价；初始化脚本固定 `SET NAMES utf8mb4` |
| **搜索接口验收** | ✓ | 关键词/向量双路、RRF、业务重排、MySQL 价格回查均通过 |
| **Redis 降级** | ✓ | Redis 不可用时保留 MySQL 关键词结果，恢复后向量召回回到 20 |

---

## 六、下次对话的启动检查清单

```bash
# 确认容器状态
docker compose ps

# 确认后端启动
curl http://localhost:8080/  # 应返回 404（无根处理器），不是 500
curl http://localhost:8080/actuator/health

# 确认 Elasticsearch
curl http://localhost:9200/_cluster/health

# 确认 Redis
docker compose exec -T redis redis-cli -a "$REDIS_PASSWORD" ping  # 应返回 PONG

# 确认 MySQL 数据库
docker compose exec -T mysql mysql -u root -p"$MYSQL_ROOT_PASSWORD" leego -e "SELECT COUNT(*) FROM product;"
```

---

## 七、优先级排序

### 立即需要做（下一对话）
1. 验证 `deepseek-v4.1-flash-1017`：运行 `AnalysisSessionEvalTest`，并实际执行一次商品深度分析，确认工具调用与 `.entity()` 结构化输出正常。
2. 重跑 `AnalysisSessionAgentToolsTest`，确认修正后的两条用例通过。
3. 提交剩余改动：`application.yml`（分析模型切换）、`README.md`、`疑难点记录.md`。

### 可以后做（P2 及以后）
1. 拆分 `AnalysisSessionServiceImpl`（约 880 行，方案见 `疑难点记录.md`）
2. session 内部协作类迁入 `analysis.session`
3. 单测补齐、Testcontainers、E2E、可观测性指标（Micrometer）、CI
4. 多模态路线

---

## 八、关键决策记录

- **商品数据导入时机**：已导入项目现有种子数据（75 商品、300 平台报价），用于向量索引验收
- **健康检查改为 `/`**：因 Actuator 端点配置复杂，改为访问根路径（必需）
- **PlatformPriceInfoTypeHandler 删除**：冗余实现，无对应实体结构
- **搜索阶段生成模型调用**：已删除 qwen 调用，从"两次致命调用"降到仅分析阶段 1 次
- **数据规模策略（2026-10-07）**：不接入自动爬虫、实时采集或实时多平台比价（抓取链路不可用），改为持续扩充商品数据集来支撑召回效果与演示。相应地，Kafka 不引入；支付、订单、购物车不在本项目建设范围内。
- **搜索分页语义（2026-10-07）**：「换一批」等同翻页，沿用首次搜索保存的完整排序列表切片，不重新召回、不重新重排。代码路径一直存在，本轮补齐前端入口。

---

## 九、代码质量检查点

- [x] `leego-server` 在 IDEA 中编译通过（2026-10-23，`AnalysisSessionEvalTest` 已实际运行）
- [ ] 全量 `mvn test` 尚未在命令行执行（本机 Git Bash 无 mvn/java）
- [x] 已提交两批改动：`bf7c466`（会话证据审计与包重组）、`57c8ed1`（SSE/ES/检索模式）
- [ ] 仍有未提交文件：`application.yml`、`README.md`、`疑难点记录.md`、两个前端文件、面试复盘文档
- [x] 命名规范一致（camelCase Java、snake_case SQL）
- [x] 注释清晰（关键逻辑有注释，无冗余注释）
---

## 十、本轮变更（2026-10-07）

- **ES 相关日志中文化**：`EsServiceImpl`、`KeywordIndexInitializer` 的日志与异常消息改为中文，术语（ES / query / count / MySQL）保留英文。
- **ES 索引启动同步加退避重试**：`KeywordIndexInitializer` 由 `@PostConstruct` 改为 `ApplicationReadyEvent` 监听，默认最多 6 次尝试、2s 起指数退避（上限 16s）。此前 ES 容器冷启动慢于应用时，一次性同步失败会被静默降级，关键词索引长期为空且不自愈。
- **补全 75 条商品的 description**：新增 `docker.mysql.init/08-fill-product-descriptions.sql`（幂等 UPDATE，只填空白描述），已应用到运行库。description 同时进入 ES（`description^1.5`）与向量语义文本 `buildSemanticText`，因此改动后必须重启应用重建两层索引。
- **搜索页接入「换一批」**：`search/page.tsx` 传递增 `pageNum` 并复用首次响应返回的 `queryId`；翻页期间保留当前商品列表，只禁用按钮；`hasMore=false` 时按钮置灰并显示「已全部展示」。
- **删除搜索请求中的废弃字段**：前端三处搜索调用（search / category / favorites 页）移除 `userId`、`gender`，`ProductSearchRequest` 类型同步删除这两个字段——身份由 JWT 提供，预算由搜索会话读取。
- **已知缺口（本轮未修）**：Redis 缺少商品 76-85 的向量（`custom-index` num_docs=75，而 `product_index_state` 85 行全部 status=1）。这 10 个 key 在某次 Redis 数据丢失后消失，而它们的内容哈希未变，导致 `selectNeedReindex` 永远不重写它们。临时修法：删除这 10 行索引状态后重启应用自动重建。

## 十、搜索缓存设计决策（已与代码对齐）

- [x] 明确商品搜索暂不实现历史问题语义缓存
- [x] 明确商品搜索只保留精确文本结果缓存规划
- [x] 精确缓存使用规范化问题、预算区间、索引版本和排序版本组成 Key
- [x] 明确商品价格快照使用短 TTL，后续再根据报价写入链路增加主动失效
- [x] 明确语义缓存只针对深度分析，Redis 保存分析请求向量与 analysisId
- [x] 明确 product_ai_analysis 作为最终分析结果持久化层

### 当前缓存实现

1. 商品搜索使用规范化 query、indexVersion、retrievalVersion 和 query hash 组成候选缓存 Key。
2. 候选缓存保存 RRF 后的 productId 和分数，TTL 默认 300 秒；预算仍在缓存命中后进入业务重排。
3. Redis 读取、写入或序列化异常按缓存未命中处理，不阻断本次搜索。
4. 当前不实现历史问题语义缓存；深度分析语义缓存仍属于后续设计。

---

## 十一、2026-10-23/24 本轮变更

### 11.0 现状修正

- 关键词召回已从 MySQL FULLTEXT 迁移到 **Elasticsearch BM25**；本文 P1 章节保留的是历史状态。
- 新增检索模式配置 `leego.rag.retrieval.mode`：`hybrid`（默认）/ `keyword` / `vector`，用于消融实验。
- ES 商品批量同步按 1000 条分批；ES socket timeout 默认 30s。
- Docker 默认端口以 README 为准：前端 3000、后端 8080、MySQL 3307、Redis 6379、ES 9200。

### 11.1 会话模块

- [x] 包结构重组：`analysis` → `agent/scoring/support`；`analysis.session` → `agent/message/recommendation/state`；测试同步迁移。
- [x] `tool_summary` 从"最后一次工具摘要"改为按调用顺序追加的 JSON 数组（上限 20 条）。
- [x] 新增 `SearchEvidence` / `RecordUsedEvidence`，`used_evidence_ids` 真实写入。
- [x] 证据检索只允许 `ANALYSIS_QA`，每次最多 2 次；登记只接受本轮返回的 `evidenceId`。
- [x] 检索过证据但未登记时拒绝完成本轮。
- [x] 提示词新增证据检索与登记规则（5.1、规则 9）。
- [x] 修正两条与实现漂移的测试（两维度选择信号 + 首轮强制追问）。
- [x] 新增 `AnalysisSessionEvalTest`（7 条用例，`@Tag("eval")`，默认排除）。

### 11.2 评测结果

- 模型：`deepseek-v4-flash-0731`
- 结果：**7/7 PASS**
- 覆盖：普通问答、首轮强制追问、推荐白名单、空候选不编造、第三轮强制检索、意图不确定、证据链路
- 报告：`leego-parent/leego-server/target/session-eval-report.md`

说明：temperature 0.0、单轮用例、预置状态，只证明关键路径可走通，不代表跨模型、多轮或并发稳定性。

### 11.3 模型配置

- [x] `leego.ai.analysis.model` 从 `qwen3.7-flash` 切换为 `deepseek-v4.1-flash-1017`。
- [ ] 尚未用该模型跑 eval 和商品深度分析（`.entity()` 结构化输出需单独验证）。

### 11.4 构建与仓库

- [x] 父 pom 移除已废弃的 `leego-AI` 模块，修复 IDEA Maven 导入失败。
- [x] `leego-server` 增加 surefire `eval` 分组排除，普通 `mvn test` 不触发真实模型调用。
- [x] `.gitignore` 忽略 `.archify/`、`scripts/`、OpenBG 本地数据。
- [x] 提交 `bf7c466`（会话证据审计与包重组）、`57c8ed1`（SSE/ES/检索模式）。

### 11.5 文档

- [x] 重写 `README.md`：同步 ES BM25、模块结构、端口、模型配置、会话护栏与评测。
- [x] 新增 `技术亮点.md`、`疑难点记录.md`。
- [x] 更新 memory `project-structure.md`。

### 11.6 待办

- [ ] 验证 `deepseek-v4.1-flash-1017`：跑 eval + 商品深度分析。
- [ ] 重跑 `AnalysisSessionAgentToolsTest`。
- [ ] 拆分 `AnalysisSessionServiceImpl`（方案见 `疑难点记录.md`）。
- [ ] session 内部协作类迁入 `analysis.session`。
- [ ] 修复 `leego-client/frontend/src/app/analyze/page.tsx` 的临时 `@ts-ignore`。
- [ ] 决定 `docs/LeeGo面试复盘-问题改进与代码审计.md` 是否入库。

### 11.7 分析归属与预算引导（2026-10-24）

- [x] 分析结果改为共享 artifact：`analysisId` 不绑定用户，精确/语义缓存 key 不含 `userId`。
- [x] `getOrCreate` / `send` 改为只校验分析存在，会话归属由 `session.user_id` 控制。
- [x] `product_ai_analysis.user_id` 降级为创建者/审计字段。
- [x] 分析接口支持可选 `budget`，只影响本次分析，不回写搜索上下文。
- [x] analyze 页在无预算时先提示，可选择无预算继续或填写预算；填预算后按新预算重新分析。
- [x] 搜索页跳转 analyze 时携带 budget。
- [x] 搜索页把 `queryId` 写入 URL，并用 `sessionStorage` 缓存首页结果，避免从分析页返回时重复请求和重复写搜索历史。
- [ ] 待验证：跨用户开 session、预算重新分析、返回搜索页不重复请求。
