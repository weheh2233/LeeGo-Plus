# LeeGo 项目整改与 AI/RAG 升级方案

> 审计日期：2026-07-30  
> 审计对象：main 分支，提交 f06e63f  
> 文档目标：将比赛功能演示版收敛为可稳定运行、可测试、可解释、适合作为实习项目展示的工程项目

> [!IMPORTANT]
> 本文严格区分“当前已实现”“代码存在但未贯通”“目标方案”和“远期路线”。Kafka、自动爬虫、图片/视频宣传分析、评论分析、价格预警、维权生成均不是当前已实现能力，公开材料不得将其写成现状。

## 1. 结论先行

LeeGo 不是一个空壳项目。当前仓库已有完整前后端、登录鉴权、Redis 缓存、Redis Vector Store、DashScope Embedding、生成式模型、收藏、历史、反馈、聊天和 Docker 部署结构，比赛期间形成的主流程具备真实工程基础。

但以实习项目展示标准衡量，目前更准确的定位仍是“AI 能力集成与功能演示版”，还不能称为完整、强健的 RAG 系统。主要原因不是功能数量少，而是：

1. 商品事实、向量文档和业务 ID 没有统一，导致搜索、收藏和分析并非稳定闭环。
2. 整个 goods.json 被按 Token 切块，没有做到“一商品一文档”。
3. 搜索在向量召回后又调用 qwen3-max 重写商品 JSON，增加主要等待时间，却没有提供不可替代的价值。
4. 没有关键词与向量的混合召回、重排、检索评测集和质量指标。
5. 理购值所需的大量质量与市场字段并不存在，当前分数及法律结论主要由模型猜测。
6. 缺少输出校验、证据引用、模型降级、分阶段耗时和自动化测试。
7. 敏感信息、默认密码、Mock、测试 Token、缺失路由和部署配置会直接降低面试可信度。

推荐将项目收敛为：

> 基于混合检索与证据增强分析的 AI 商品搜索和个人消费决策系统

核心展示链路：

~~~text
短信登录自动注册
-> 语义/关键词商品搜索
-> 可解释业务重排与平台价格快照
-> 程序计算个人理购值
-> RAG 生成有证据的消费分析
-> 收藏、历史、反馈
-> 基于分析证据继续追问
~~~

## 2. 审计范围与验证状态

### 2.1 仓库结构

| 模块 | 责任 |
| --- | --- |
| leego-client | Next.js 16 前端、页面、API 客户端和代理路由 |
| leego-parent/leego-common | JWT、统一响应、异常、拦截器、Redis 配置 |
| leego-parent/leego-pojo | Entity、DTO、VO |
| leego-parent/leego-server | Controller、Service、Mapper、Prompt |
| leego-parent/leego-AI | DashScope、Redis Vector Store、聊天记忆、向量初始化 |
| leego-parent/leego-web | Spring Boot 启动模块和 application.yml |
| 根目录 | Dockerfile、Compose、部署脚本和文档 |

### 2.2 已完成的只读验证

- Docker 29.3.1 与 Compose 5.1.1 可用。
- docker compose config --quiet 可以解析当前 Compose，仅提示 version 字段已废弃。
- Node 24、npm 和 pnpm 可用，但 leego-client/node_modules 不存在。
- Java、Maven 和 Maven Wrapper 当前不可用，因此未在本机完成后端编译。
- 当前机器未执行完整 Docker build 和端到端主流程，不把历史上“曾经跑通”替代为本次验证结果。
- goods.json 可解析，共 75 个商品；字段只有 id、name、brand、category、image、prices、shops，其中 description 和有效 image 数量均为 0。
- 工作区已有用户未提交修改：DEPLOYMENT.md、docker-compose.yml、从零部署教程.md 和 leego-client/.dockerignore。本文档工作不覆盖这些修改。

## 3. 当前系统与真实 AI 链路

### 3.1 当前主流程

~~~mermaid
flowchart LR
    UI[Next.js 搜索页] --> API[POST /api/v1/product/search]
    API --> Cache{搜索结果缓存}
    Cache -->|命中| Result[返回商品]
    Cache -->|未命中| Query[keyword + budget + gender]
    Query --> Embed[DashScope text-embedding-v4]
    Embed --> Redis[Redis Vector Store]
    Redis --> Docs[Top 3 文本块]
    Docs --> LLM[qwen3-max 生成商品 JSON 和标签]
    LLM --> Result
    Result --> History[保存搜索历史]
    Result --> Analyze[点击深度分析]
    Analyze --> LLM2[qwen3-max 生成理购值和分析]
~~~

当前代码位置：

- 搜索编排：leego-parent/leego-server/src/main/java/com/leego/service/impl/AIShopSearchServiceImpl.java，search 方法约 63-103 行。
- 向量检索：同文件 searchFromVectorStore 方法约 197-241 行。
- 搜索阶段生成模型：同文件 analyzeAndRecommendByAI 方法约 247-284 行。
- 深度分析生成模型：ProductAnalysisServiceImpl.java，analyzeProductsSync 方法约 53-101 行。
- 前端搜索超时 20 秒、分析超时 60 秒：leego-client/src/config/api.ts。

### 3.2 当前模型不是 Cross-Encoder

| 组件 | 当前实际角色 | 是否 Cross-Encoder |
| --- | --- | --- |
| text-embedding-v4 | 分别编码查询与文档，再做向量相似度检索，属于 Bi-Encoder/Dual-Encoder 路线 | 否 |
| Redis Vector Store | 保存向量并执行近邻搜索，不是模型 | 否 |
| qwen3-max | 生成商品 JSON、标签、理购值和分析文本 | 否 |
| Reranker | 当前代码和依赖中不存在 | 不适用 |

Embedding 模型没有明显选错。问题在于把它当作完整排序器使用，以及让 qwen3-max 承担本可由程序完成的商品结构化和标签计算。

### 3.3 对“两次致命调用”说法的校正

该说法方向基本正确，但模型类型和调用次数需要精确描述：

1. 第一次是查询 Embedding API，不是生成式大模型。只要保留语义检索就不能完全取消，但应移除 budget、gender，并缓存规范化查询向量。
2. 当 0.7 阈值无结果时，代码再次调用 similaritySearch，通常会再次执行查询 Embedding，然后以 0.5 阈值搜索。
3. 向量检索后调用 qwen3-max 才是搜索冷路径的主要生成调用。这一步只为重写商品 JSON 和生成标签，可以从搜索链路移除。
4. 用户点击深度分析后，再调用一次 qwen3-max。它是独立业务动作，不属于同一次搜索，但仍需通过流式输出、缓存和降级优化体验。
5. 当前 goods.json 没有商品详情，所谓“发送大量名称、详情”并不完全准确；更严重的是 Token 切块可能让一个文档包含多个商品或半个商品。

### 3.4 实际使用的聊天模型存在配置冲突

- application.yml 配置 qwen-plus。
- leego-AI/config/SaaLLMConfig.java 中 QWEN_MODEL 硬编码为 qwen3-max。
- qwenChatClient 明确注入自定义 qwen Bean，因此搜索、分析和聊天实际使用 qwen3-max。
- ProductAnalysisServiceImpl 的字段名为 qwen3ChatClient，但构造器注入名是 qwenChatClient，命名进一步模糊运行事实。

目标方案统一使用环境变量：

- AI_EMBEDDING_MODEL：默认 text-embedding-v4。
- AI_ANALYSIS_MODEL：默认 qwen-plus。
- AI_SUPPORT_CHAT_MODEL：默认 qwen-plus。
- qwen3-max 仅作为离线质量对照或可选高质量模式，不进入搜索链路。

最终模型选择必须由同一评测集上的准确性、结构化成功率、首字耗时、总耗时和成本共同决定。

## 4. 问题清单与代码位置

### 4.1 P0：安全与可运行性

#### P0-01 敏感信息已经进入受版本控制文件

位置：

- 根目录 .env 与 .env.example 均被 Git 跟踪。
- leego-parent/leego-web/src/main/resources/application.yml 包含 DashScope Key、数据库密码、Redis 密码和 JWT Secret。
- docker-compose.yml 当前包含实际 DashScope Key 和弱默认密码。

影响：

- Key 即使从当前文件删除，历史提交中仍可能存在。
- 任何公开仓库访问者都可能滥用模型额度或伪造 JWT。

整改：

1. 立即在供应商控制台撤销并轮换已暴露的 DashScope Key。
2. 生成新的 JWT Secret 和部署密码。
3. 根目录新增 .gitignore，停止跟踪 .env；.env.example 只保留占位符。
4. application.yml 只引用环境变量，并为本地、测试、生产建立 profile。
5. 评估使用 git-filter-repo 清理历史。历史改写会影响协作者，必须单独执行；无论是否清理，密钥轮换都是第一步。

验收：

- git grep 和密钥扫描工具不再命中有效密钥。
- 缺少 DASHSCOPE_API_KEY 时后端给出清晰启动错误，不静默使用仓库默认值。

#### P0-02 Docker 健康检查与依赖不一致

位置：

- docker-compose.yml 的后端健康检查访问 /actuator/health。
- leego-parent/leego-web/pom.xml 未引入 spring-boot-starter-actuator。

影响：后端即使启动成功也会被判定 unhealthy，影响一键部署可信度。

整改：引入 Actuator，只暴露 health 与 info；健康检查使用 /actuator/health/readiness，并为 Redis、MySQL、DashScope 分开定义“启动必须”和“能力可降级”。

#### P0-03 容器内外 API 地址混用

位置：

- leego-client/next.config.ts 的 rewrite 固定指向 localhost:8080。
- leego-client/src/app/api/proxy/route.ts 固定指向 localhost:8080。
- chat 与 fetch-url 路由固定指向 127.0.0.1:8080。
- docker-compose.yml 将 NEXT_PUBLIC_API_BASE_URL 默认写成浏览器侧 localhost。

影响：

- Next.js 容器内 localhost 指向前端容器自身，不是 backend 服务。
- 部署到远程服务器后，浏览器中的 localhost 指向访问者电脑。

整改：

- 浏览器统一访问同源 /api。
- Next.js 服务端使用 INTERNAL_API_BASE_URL=http://backend:8080。
- 本地非容器开发单独配置 http://localhost:8081；容器内部 backend 仍使用 8080。
- 删除重复 proxy/rewrite 路径，保留一种代理策略。

#### P0-04 新数据库没有商品数据，商品 ID 闭环不成立

位置：

- docker.mysql.init/init.sql 创建 product、platform、platform_price，但未插入 75 条演示商品。
- 搜索响应 ProductInfo 没有 productId。
- leego-client/src/app/search/page.tsx 的 generateProductId 使用商品名生成 32 位哈希。
- user_favorite.product_id 外键关联 product.id。

影响：全新 Docker 数据库中，收藏哈希商品 ID 通常找不到外键记录；分析和收藏还信任客户端传入的商品名与价格。

整改：

- 将演示数据一次性导入 MySQL。
- 搜索必须返回真实 productId。
- 收藏仅接收 productId，由后端生成可信快照。
- 分析仅接收 productId、queryId 和预算，由后端回查商品事实。

#### P0-05 短信自动注册后的默认密码不安全

位置：

- UserServiceImpl.loginBySmsCode 在用户不存在时调用 autoRegisterByPhone。
- autoRegisterByPhone 给所有用户设置默认密码 123456。
- encryptPassword 使用无盐 MD5。

业务决策：

- 保留“短信登录时未注册则自动注册”。
- 自动注册用户处于“未设置密码”状态。
- 用户通过登录后的个人中心或短信校验设置密码后，才允许账号密码登录。
- 使用 BCrypt 或 Argon2，不再使用 MD5。

#### P0-06 验证码和 Token 日志泄露

位置：

- SmsCodeUtil 记录完整手机号与验证码。
- UserServiceImpl.sendSms 将验证码放入响应。
- JwtTokenInterceptor 记录完整 Token。

整改：

- 建立 SmsSender 接口。
- demo profile 可以返回演示验证码，但必须明确标记；production profile 不返回、不记录验证码。
- 日志只记录脱敏手机号、traceId 和结果。
- 禁止记录完整 JWT、Prompt、密钥和模型原始敏感输入。

#### P0-07 客户端 userId 与 JWT 身份重复

位置：

- AISearchRequest、ProductAnalyzeRequest、AddFavoriteDTO 都接收 userId。
- 搜索和分析 Controller 未从 HttpServletRequest 获取 Token userId。

影响：身份来源不唯一，搜索历史可能被伪造；收藏虽然二次校验，但接口设计冗余。

整改：所有受保护接口只从 JWT 获取 userId，请求体删除 userId。Controller 不再捕获所有异常后返回模糊超时消息，由统一异常处理器输出一致错误码。

**整改状态（2026-10-07 复核）**：身份部分已整改。`AISearchRequest`（keyword / budget / queryId / pageNum / pageSize）、`ProductAnalyzeRequest`（productId / queryId）、`AddFavoriteDTO`（productId）均已不含 userId；Controller 统一从 `request.getAttribute("userId")` 取身份；前端三处搜索调用（search / category / favorites 页）残留的 `userId`、`gender` 字段已删除。**异常处理部分未整改**：`AIShopSearchController` 仍 `catch (Exception)` 后返回含糊的「AI服务调用超时，请稍后再试」，且项目内没有 `@RestControllerAdvice` 统一异常处理器。

#### P0-08 Mock、测试 Token 与测试页面可进入应用代码

位置：

- leego-client/src/lib/api-client.ts 内置整套随机 Mock。
- AuthContext.tsx 接受 test_token_123456 绕过后端登录。
- src/app/api-test/page.tsx 是可访问的测试页面。
- src/app/category/page.tsx 使用分类 Mock。

整改：

- 生产构建完全不包含测试登录旁路。
- Mock 移至测试夹具或独立 Storybook/MSW 环境。
- api-test 路由只在显式开发标志下注册，或删除并由 Apifox/自动测试替代。

#### P0-09 注册入口与真实业务冲突

位置：

- 登录页和移动端 Header 链接 /register，但不存在该页面和独立注册接口。

整改：删除“立即注册”入口，改为“短信登录即自动注册”；账号密码标签明确只适用于已设置密码的用户。

### 4.2 P1：检索与数据质量

#### P1-01 JSON 被当成整篇文本切块

位置：leego-AI/config/InitVectorDatabaseConfig.java。

当前行为：

- TextReader 读取整个 goods.json。
- TokenTextSplitter 按 Token 切块。
- 每个块没有稳定 productId，也没有保证 JSON 对象边界。

附带问题：

- 使用 Charset.defaultCharset，跨 Windows/Docker 可能编码不一致。
- 幂等标记只哈希 source 路径，不哈希文件内容，文件改变后仍可能跳过更新。
- 标记在 vectorStore.add 之前写入；Embedding 失败时也可能留下“已初始化”标记。
- 没有删除、更新、索引版本和失败恢复。

整改：删除运行时 JSON TextReader 链路，由 MySQL 聚合后直接创建“一商品一 Document”。

#### P1-02 已写过数据库向量化，但整个实现被注释

位置：leego-server/service/impl/ProductVectorServiceImpl.java。

该文件已经包含从 ProductMapper 聚合商品和平台报价的思路，但整类注释，当前不会执行。可借鉴聚合逻辑，不建议直接取消注释，因为它仍有每次全量重建、动态价格进入向量文本和更新一致性等问题。

#### P1-03 预算与性别污染语义查询

位置：AIShopSearchServiceImpl.buildSemanticQuestion，约 117-127 行。

当前 queryText 形如“跑步鞋 预算500 性别男”。索引文本没有对应结构化语义，预算数值和性别会稀释核心需求。

整改：

- Embedding 输入只包含规范化需求文本。
- 预算作为过滤、加权和标签依据。
- 第一阶段移除账户性别对搜索的自动影响。
- 未来如需要男款、女款、中性、儿童，增加用户显式选择的 audience 和商品结构化字段，不根据账户性别推断。

额外缺陷：前端当前把数据库 gender=1 映射为“女”，其余值映射为“男”，与数据库 1=男、2=女相反。

#### P1-04 搜索生成模型调用可避免

位置：AIShopSearchServiceImpl.analyzeAndRecommendByAI。

模型当前负责：

- 从候选文本复制商品名、图片、平台和价格。
- 生成“符合预算”“性价比之选”等标签。
- 按 JSON 返回。

这些字段应由 MySQL 和业务规则确定。移除该调用后，冷搜索从“一次或两次 Embedding + 一次 qwen3-max”收敛为“一次 Embedding + 本地检索/排序”。

#### P1-05 混合召回和重排（已落地，持续评测）

当前实现已经完成：

- 关键词召回：MySQL FULLTEXT topK=20；单个中文字符额外使用 `LIKE` 兜底。
- 向量召回：DashScope Embedding + Redis Vector Store topK=20，阈值配置 `leego.rag.vector-threshold`，默认 0.68。
- RRF 融合：`Σ 1 / (60 + rank)`，两路重复商品累加分数并去重。
- 业务重排：以 RRF 相关性为主，实时加入预算适配、信息完整度和商品搜索热度。
- 有词法命中时只保留词法相关候选；无词法命中时按最高 RRF 分数的相对阈值过滤，默认 0.90，并按 `pageSize` 保底。
- 最终分页返回，默认每页 3 个，接口允许 `pageSize` 1 到 10。
- 当前没有 Cross-Encoder；向量召回异常会隔离，关键词结果仍可降级返回。

#### P1-06 缓存键没有数据与模型版本

位置：

- AIShopSearchServiceImpl.generateCacheKey。
- ProductAnalysisServiceImpl.generateAnalysisCacheKey。

问题：

- 搜索缓存不含 indexVersion、rankerVersion。
- 分析缓存只含商品名、预算、性别，不含 productId、商品更新时间、Prompt 版本、评分规则版本和模型。
- 商品报价或 Prompt 改变后，24 小时内仍可能返回旧结果。

目标缓存键：

- 搜索：normalizedQuery + budgetBucket + indexVersion + rankerVersion。
- 查询向量：normalizedQuery + embeddingModel。
- 分析：productId + productVersion + queryId + budgetBucket + scoringVersion + knowledgeVersion + promptVersion + model。

#### P1-07 标注异步的方法实际上同步执行

位置：AIShopSearchServiceImpl.search 内部直接调用同类的 saveSearchHistoryAsync。

Spring AOP 的 @Async 对同类内部调用不生效，仓库中也未找到 @EnableAsync。当前“异步保存历史”不能作为性能优化能力宣称。

整改优先级：

1. 搜索历史写入先保持简单同步并测量。
2. 如确有耗时，拆到独立 Bean 并配置受控线程池。
3. 更长期可使用 Outbox，不为当前规模引入 Kafka。

### 4.3 P1：AI 分析可靠性

#### P1-08 理购值缺少输入证据

product-analysis-prompt.txt 要求模型评估耐用性、性能参数、销量、市占率、保值率、品牌技术实力等，但 ProductAnalyzeRequest 只传商品名和平台价格。

结果：

- U、M、W 及最终分数不可复现。
- 同商品重复调用可能分数不同。
- 无法写断言测试。
- “市场表现”“功能接近于零”等表述可能完全没有数据来源。

目标：程序计算理购值，模型只解释。完整定义见第 7 节。

#### P1-09 法律结论和条文缺少知识来源

当前法律条文写在 Prompt 示例中，模型可凭记忆补充，并直接输出“构成虚假广告”等强结论。

整改：

- 文案改为“合规风险提示”，不做违法认定。
- 法规按条款切分，保存名称、条号、版本、生效日期和来源链接。
- 只有检索到证据时才引用，输出 sourceId。
- 商品宣传语、检测报告或评论证据缺失时，明确“当前信息不足”。

#### P1-10 输出校验和降级不足

ProductAnalysisServiceImpl 只清理 Markdown 围栏后反序列化 JSON。解析失败直接让整个分析失败。

目标：

- 使用结构化输出 Schema。
- 校验分数范围、等级枚举、商品 ID、证据引用、文本长度。
- 最多一次格式修复重试。
- 仍失败时返回程序评分、证据和“AI 解读暂不可用”，页面继续可用。

#### P1-11 搜索、分析、聊天共享有记忆 ChatClient

SaaLLMConfig 的 qwenChatClient 默认挂载 Redis MessageChatMemoryAdvisor；搜索和分析没有传独立 conversationId。

风险：

- 非对话请求产生无意义 Redis 访问。
- 默认会话可能造成搜索、分析或用户间上下文污染。
- AIChatServiceImpl 又把客户端历史拼成 Prompt，与服务端记忆重复。

整改：

- searchClient：删除。
- analysisClient：无记忆、低 temperature、结构化输出。
- supportChatClient：独立客服 Prompt 与记忆命名空间。
- evidenceChatClient：以 userId、productId、analysisId 组成会话边界。
- 客户端不允许提交 system 角色覆盖服务端安全 Prompt。

#### P1-12 VIP 追问同一会话目前只能串行生成

位置：

- `leego-parent/leego-server/src/main/java/com/leego/service/impl/AnalysisSessionServiceImpl.java:221` 使用 `SELECT ... FOR UPDATE` 锁定会话。
- `leego-parent/leego-server/src/main/java/com/leego/service/impl/AnalysisSessionServiceImpl.java:245` 检查同一会话是否已有 `GENERATING` 助手消息。
- `leego-parent/leego-server/src/main/java/com/leego/mapper/AnalysisSessionMapper.java:101` 统计生成中的助手消息。

问题：

- 同一 `sessionId` 同时提交多个追问时，后到请求会等待数据库事务锁，随后返回“当前会话已有回复正在生成”，不会排队执行，也不会并行生成。
- 这是当前保护会话状态和 Redis 对话记忆一致性的实现，但“拒绝并发”是否符合产品预期仍未最终确认。
- 不同用户或不同会话之间不受这条规则限制；该问题不是全局用户请求串行化。

待决策与整改方向：

1. 若产品要求严格保持上下文顺序，保留串行策略，并将前端状态、冲突码和重试提示统一为可感知的排队/稍后重试体验。
2. 若产品需要同一会话并发追问，必须先定义消息排序、上下文快照、取消旧请求和 Redis/MySQL 持久化规则，再移除或改造 `GENERATING` 检查，不能直接放开并发。

验收：

- 明确同一 `sessionId` 的并发策略（拒绝、排队或并行）。
- 通过两个并发请求验证数据库状态、SSE 事件顺序、Redis 记忆和页面展示结果一致。

**状态（2026-10-07）**：仍未决策，实现保持「拒绝并发」不变；这是当前唯一一条未收口的 P1 项，已单独记录在 `待解决问题清单（给人看的版本-新版）.md`。

### 4.4 P2：接口、前端与仓库整洁度

| 问题 | 位置 | 处理 |
| --- | --- | --- |
| 两套 API 封装并存 | src/lib/api.ts、src/services/ApiService.ts | 收敛到一套 typed client |
| 响应结构有时是数组、有时包 list | Mock、类型和真实接口 | 由 OpenAPI/契约测试统一 |
| 完整商品 JSON 放 URL | search/page.tsx -> analyze/page.tsx | 只传 productId 与 queryId |
| SSE 后端存在但前端未用 | /product/analyze 与 /analyze/sync | 改成类型化 SSE，保留同步兼容 |
| Coze 命名和 127.0.0.1 残留 | src/server.ts、src/app/api/chat、fetch-url | 改成业务命名和统一内部地址 |
| 示例组件残留 | LeeGoExampleComponent、LeeGoDocExampleComponent | 确认无引用后删除 |
| api-test 可访问 | src/app/api-test | 移入测试工具或仅开发注册 |
| 分类页 Mock | src/app/category | 接真实分类或从展示入口移除 |
| 重复 frontend 子目录 | leego-client/frontend | 确认无引用后删除 |
| aaa.txt 等临时文件 | leego-AI/src/main/java/com/leego/aaa.txt | 归档有价值内容，其余删除 |
| npm 与 pnpm 双锁文件 | package-lock.json、pnpm-lock.yaml | 统一 pnpm，并让 Docker 使用同一锁文件 |
| 多份过时联调文档 | leego-client 下多个 README | 合并为当前文档或归档 |
| 默认商品图是固定饮料图 | public/default-product.png | 使用中性商品占位图 |

## 5. 目标架构

~~~mermaid
flowchart TB
    Client[Next.js 客户端] --> Gateway[同源 API / 鉴权]

    subgraph Search[商品检索]
        Normalize[查询规范化] --> Lexical[MySQL 关键词召回]
        Normalize --> Dense[Embedding + Redis 向量召回]
        Lexical --> Fusion[RRF 融合]
        Dense --> Fusion
        Fusion --> Rank[预算与业务重排]
        Rank --> Hydrate[按 productId 回查 MySQL]
    end

    Gateway --> Normalize
    Hydrate --> Client

    subgraph Analysis[个人消费决策]
        Score[程序评分引擎]
        Evidence[商品/风险/法规证据检索]
        LLM[无记忆分析模型]
        Validate[Schema 校验与降级]
        Score --> LLM
        Evidence --> LLM
        LLM --> Validate
    end

    Gateway --> Score
    Gateway --> Evidence
    Validate --> SSE[SSE: score/evidence/delta/complete]
    SSE --> Client

    MySQL[(MySQL 商品事实源)] --> Lexical
    MySQL --> Hydrate
    MySQL --> Score
    MySQL --> Indexer[幂等索引同步]
    Indexer --> DenseStore[(Redis Vector Store)]
    DenseStore --> Dense
~~~

### 5.1 技术边界

- MySQL：商品、平台报价、分析结果、索引状态的事实源。
- Redis Vector Store：商品语义向量和检索元数据。
- Redis Cache：搜索、查询向量、分析结果和聊天记忆，使用不同 key namespace。
- DashScope Embedding：语义召回。
- DashScope Chat：分析解读、主页 AI 客服和证据追问。
- Kafka：当前不采用。未来只有出现持续高吞吐采集、多服务和多消费者时再评估。

## 6. 商品数据与向量索引设计

### 6.0 三层数据职责与流转

改造后必须把 MySQL、Redis Vector Store 和 Redis Cache 分开理解：

| 层 | 职责 | 存什么 | 不存什么 |
| --- | --- | --- | --- |
| MySQL | 业务事实源 | 商品、平台、平台报价、价格历史、收藏、搜索历史、反馈、最终 AI 分析结果 | 查询向量、SSE 临时状态、短期搜索缓存 |
| Redis Vector Store | 检索索引 | 一商品一 Document 的向量、productId、品牌、分类、索引版本等 metadata | 商品事实主数据、完整价格历史、最终业务记录 |
| Redis Cache | 加速与临时状态 | 查询 embedding、搜索 productId 排名、商品事实快照、分析缓存、SSE 重连状态、聊天短期记忆 | 需要长期审计和追溯的最终结果 |

商品向量索引不是直接从 `goods.json` 读取，也不是把数据库整行 JSON 原样塞进 Redis。目标流程是：

~~~text
MySQL product
+ platform_price
+ platform
+ 可选 price_history 摘要
-> 多表联查聚合为 ProductIndexDocument
-> 生成稳定的 semanticText 和 metadata
-> text-embedding-v4 向量化
-> 写入 Redis Vector Store
~~~

`semanticText` 只放适合语义检索的稳定信息，例如商品名称、品牌、分类、用途、描述、关键规格和价格区间。平台报价可以作为摘要进入检索文本，但**完整价格历史和实时价格明细不进入主 Embedding 文本**，避免价格频繁变化导致向量索引反复重建。搜索命中后再根据 `productId` 从 MySQL 回查最新商品事实和平台报价。

建议的向量文档结构：

~~~text
text:
商品名称: 特步 氢风6.0 跑步鞋
品牌: 特步
分类: 运动鞋 / 跑步鞋
适用需求: 日常慢跑, 通勤, 轻量
商品描述: ...
价格区间: 200-300 元
平台报价摘要: 京东 249 元, 天猫 259 元, 拼多多 239 元

metadata:
productId=75
brand=特步
category=运动鞋
subCategory=跑步鞋
indexVersion=product-index-v1
productVersion=...
embeddingModel=text-embedding-v4
~~~

Redis Cache 需要拆 key namespace，不能继续把“用户问题 + AI 生成结果”粗糙地混在一起：

~~~text
query:embedding:{normalizedQueryHash}:{embeddingModel}
search:result:{queryHash}:{indexVersion}:{rankerVersion}
product:snapshot:{productId}:{productVersion}
analysis:result:{productId}:{queryId}:{scoringVersion}:{promptVersion}:{model}
analysis:stream:{analysisId}
chat:home:{userId}:{conversationId}
chat:evidence:{userId}:{productId}:{analysisId}:{conversationId}
~~~

需要写回 MySQL 的是长期有业务价值、需要审计和复现的结果：

- `user_search_record`：保存 `queryId`、规范化查询、预算、返回的真实 `productId` 列表、检索版本。
- `product_ai_analysis`：保存 `analysisId`、`productId`、`queryId`、理购值、分项分数、证据、模型、Prompt 版本、评分版本和生成时间。
- `user_favorite`：只围绕真实 `productId` 收藏；必要时额外保存快照版本。
- `user_feedback`：保存用户反馈和关联的 `productId`、`analysisId`。

不需要长期写回 MySQL 的是纯加速数据，例如查询 embedding、短期搜索缓存、SSE 临时进度和可删除的商品快照缓存。

### 6.1 数据迁移

1. 编写一次性种子导入，将 75 条 goods.json 数据映射到 product、platform、platform_price。
2. productId 使用 MySQL 主键，product_code 使用稳定业务码，不使用名称哈希。
3. 商品与平台报价建立外键和唯一约束。
4. goods.json 可保留在 test fixture 或 seed 目录，退出运行时 RAG 初始化链路。
5. README 明确价格为离线演示快照，不宣称实时、多平台全网比价。

### 6.2 一商品一向量文档

建议文档内容：

~~~text
商品名称: 特步 160X 3.0 竞速碳板跑鞋
品牌: 特步
一级分类: 运动鞋
二级分类: 跑鞋
适用需求: 跑步, 竞速, 碳板
商品描述: ...
关键规格: ...
~~~

建议 metadata：

~~~json
{
  "productId": 74,
  "brand": "特步",
  "category": "运动鞋",
  "subCategory": "跑鞋",
  "contentHash": "...",
  "productVersion": "...",
  "embeddingModel": "text-embedding-v4"
}
~~~

价格和店铺报价不进入主要 Embedding 文本，避免每次价格变化都重新向量化；检索完成后从 MySQL 获取最新快照。

### 6.3 索引同步

当前采用“幂等同步 + 手动重建”：

1. 启动时读取 product.updated_at 和 semanticContentHash。
2. 与 product_index_state 对比，只处理新增、语义字段变化和删除商品。
3. Embedding 成功后再提交索引版本，失败记录状态与错误，不写“已完成”假标记。
4. 提供受保护的内部重建命令或管理端点，禁止公开匿名调用。
5. 每次索引发布生成 indexVersion，搜索缓存键包含该版本。

未来有商品后台或真实数据接入后，使用 Outbox + worker：

~~~text
MySQL 商品事务
-> product_index_outbox
-> worker 重试聚合与向量 upsert
-> product_index_state
~~~

该规模不需要 Kafka。Kafka/CDC 只保留为高吞吐扩展讨论。

## 7. 混合检索与业务重排

### 7.0 先看这一节：我们到底有没有多路召回、Fusion 和 Reranker？

这几个词容易混在一起，先给出结论：

| 能力 | 当前代码 | 说明 |
| --- | --- | --- |
| 多路召回 | 有：MySQL FULLTEXT + Redis Vector Store | 两路各取 topK=20，异常相互隔离 |
| Fusion | 有：RRF | 只按两路名次融合，不直接裸加原始分数 |
| 线性加权 | 没有 | 不直接对 BM25 分数和向量相似度做裸相加 |
| Reranker | 没有独立模型 Reranker | 有：程序化、可解释的业务重排 |
| Cross-Encoder | 没有 | 第一版不默认引入，评测证明需要时再接入 |
| 大模型排序 | 无 | 搜索阶段生成模型调用固定为 0 |

当前真实链路是：

~~~text
查询规范化
-> MySQL FULLTEXT 关键词召回(topK=20)
-> DashScope Embedding + Redis Vector Store 向量召回(topK=20, threshold=0.68)
-> RRF 融合去重
-> 词法过滤或相对 RRF 阈值过滤
-> 业务重排与 MySQL 回查
-> 分页返回商品和平台报价快照
~~~

因此当前可以称为“关键词/向量双路召回 + RRF + 程序化业务重排”，但不能称为 Cross-Encoder 重排。

这里有两个不同层次：

1. **RRF 是 Fusion**：只根据两路结果的排名融合，不是模型，也不是把两个原始分数直接相加。
2. **业务重排是 Reranker**：用程序计算可解释特征并重新排序，例如预算适配、型号命中、报价新鲜度和信息完整度。

第一版不使用 Cross-Encoder，也不让大模型负责排序。后续只有在离线评测证明“召回已经足够，但 Top 3 排序仍然不理想”时，才考虑增加模型型 Reranker。

### 7.1 请求规范化

- 去除多余空白、无意义标点和重复词。
- 保留品牌、型号、品类、用途等语义词。
- 建立小型、可版本化的同义词表，例如“跑步鞋/跑鞋”“降噪耳机/主动降噪耳机”。
- 不使用生成模型改写每个查询；只有离线分析发现长自然语言查询召回明显不足时，再评估轻量 Query Rewrite。
- budget 不进入向量文本。
- gender 从第一阶段搜索请求移除。

### 7.2 双路召回

1. 关键词路：名称、品牌和分类的 MySQL FULLTEXT 召回，取 topK=20；单字中文查询使用 `LIKE` 兜底。
2. 向量路：DashScope Embedding + Redis Vector Store，取 topK=20，默认相似度阈值 0.68。
3. 两路失败隔离：Embedding 不可用时关键词搜索仍可返回；MySQL 关键词异常时向量搜索可降级。

关键词路的技术选型要区分清楚：

- 如果使用支持 BM25 的检索引擎，可以准确称为 **BM25 召回**。
- 如果保留 MySQL ngram FULLTEXT，只能称为**关键词/全文检索召回**，不要直接把它写成 BM25。
- 当前项目优先保留 Redis Vector Store，不额外引入 Chroma 或 FAISS；它们都是向量存储/检索组件，不能替代关键词召回。
- 如果后续必须使用严格 BM25，可以评估 Redis Search 或 Elasticsearch/OpenSearch，但应先衡量新增服务和部署成本。

### 7.3 融合与重排

基础融合采用 Reciprocal Rank Fusion：

~~~text
rrfScore(product) = Σ 1 / (60 + rank)
~~~

随后使用可解释业务特征重排：

- 商品名精确命中。
- 品牌、型号、分类命中。
- RRF 融合相关性。
- 最低报价是否在预算内。
- 超预算比例。
- 平台报价数量与数据新鲜度。
- 数据完整度。

候选过滤和预算策略：

- 有词法命中：只保留词法相关候选。
- 无词法命中：保留 `RRF 最高分 × 0.90` 以上候选，至少保留当前页所需数量。
- 有预算：预算适配参与排序，但不作为硬性删除条件。

响应只返回真实商品字段和 matchReasons，不让模型创造商品或平台报价。

### 7.4 Cross-Encoder 的位置

当前不部署 Cross-Encoder。定义 Reranker 接口：

~~~text
rerank(query, candidates) -> rankedCandidates
~~~

默认实现为业务重排。只有离线评测证明 Recall 足够但前三排序持续不佳时，才比较：

- 云端 Reranker：部署简单，但增加网络、费用和供应商依赖。
- 本地 Cross-Encoder：无按次费用，但增加 Python/模型容器、内存和启动成本。
- LLM 排序：延迟和不稳定性最高，不作为默认方案。

## 8. 理购值与证据增强分析

### 8.1 领域定义

理购值是“个人购买适配分”，不是商品绝对质量分，也不是违法概率。它回答：

> 在用户本次需求、预算和当前可验证信息下，这个商品是否值得进一步考虑？

### 8.2 程序评分

初始评分维度：

| 维度 | 默认权重 | 数据来源 |
| --- | ---: | --- |
| 需求匹配 | 35% | queryId、关键词/向量融合结果、匹配字段 |
| 预算适配 | 30% | 用户预算、最低平台报价、超预算比例 |
| 价格竞争力 | 20% | 同一商品各平台报价的中位数、最低价与价差 |
| 信息完整度 | 15% | 描述、规格、来源、更新时间、报价覆盖 |
| 已验证风险扣分 | 最多 -30 | 有 sourceId 的宣传、价格或证据风险 |

计算原则：

- 所有子分为 0-100，最终分 clamp 到 0-100。
- 用户未提供预算时，不虚构预算分；对其余有效维度重新归一化权重。
- 没有质量、销量、评论、检测报告时，不生成这些分项。
- 信息缺失主要降低 evidenceConfidence，不把“没有数据”直接等同于“商品差”。
- 评分规则使用 scoringVersion，单元测试覆盖边界值。

建议等级：

| 分数 | 等级 | 含义 |
| --- | --- | --- |
| 80-100 | 推荐考虑 | 与当前需求和预算较匹配，未发现高置信风险 |
| 60-79 | 可以考虑 | 基本匹配，但存在价格、信息或替代方案问题 |
| 40-59 | 谨慎考虑 | 适配度一般或证据不足 |
| 0-39 | 不建议当前购买 | 明显不匹配、严重超预算或存在已验证高风险 |

### 8.3 分析 RAG

分析阶段检索三类证据：

1. 商品事实：名称、规格、描述、平台报价、更新时间。
2. 风险知识：按类别维护的可核验风险规则和判断条件。
3. 法规与消费指南：按条款切分，带来源、版本和生效日期。

生成模型输入必须包含：

- 程序分项分与评分版本。
- 商品事实列表。
- evidenceId/sourceId、来源标题和摘要。
- 数据缺口。
- 明确约束：不得修改理购值，不得补造销量、性能、医学功效或法律事实。

输出必须包含：

- productId、analysisId。
- ligouValue、ligouLevel。
- scoreBreakdown。
- evidenceConfidence。
- summary。
- risks，每项带 evidenceIds。
- alternatives。
- model、promptVersion、knowledgeVersion、generatedAt。

### 8.4 缓存与持久化

- Redis 保存短期结果和 SSE 重连状态。
- product_ai_analysis 表保存最终分析、输入版本、模型、Prompt、证据和状态，避免该表继续处于“只建表不使用”状态。
- 商品、评分规则、知识库、Prompt 或模型版本变化时自动失效。

## 9. SSE、异步任务与 WebSocket

### 9.1 单商品文本分析

主接口使用类型化 SSE：

| event | data | 作用 |
| --- | --- | --- |
| score | 理购值、等级、分项分、置信度 | 快速展示确定性结果 |
| evidence | 商品事实、证据、数据缺口 | 让用户先看到依据 |
| delta | AI 解读文本片段 | 改善等待体验 |
| complete | 完整且已校验的分析对象 | 最终落库和渲染 |
| error | 错误码、可用降级结果 | 模型失败时页面仍可用 |

同步 JSON 接口调用同一底层服务，供 Apifox、自动化测试和不支持流式的客户端使用。

### 9.2 WebSocket 边界

当前不为单向分析引入 WebSocket。只有出现以下需求时才启用：

- 用户实时打断、暂停或恢复模型。
- 语音双向对话。
- 一个连接控制多个并发任务。
- 实时协作。

WebSocket 只解决双向通知，不替代任务持久化、重试和 worker。

### 9.3 图片与视频任务

未来图片/视频宣传分析使用异步任务：

~~~text
POST 创建 analysisJob
-> worker 执行 OCR/抽帧/ASR/VLM
-> 状态 queued/running/succeeded/failed
-> Redis/MySQL 保存进度和结果
-> SSE 或 WebSocket 通知客户端
~~~

## 10. 两类聊天能力

### 10.1 主页 AI 客服

- 入口：首页。
- 能力：平台功能、搜索引导、一般消费常识。
- 数据：FAQ/使用知识库，可选最近搜索摘要。
- 记忆：userId + conversationId。
- 限制：不生成商品评分，不宣称法律或医学结论。

### 10.2 分析页证据追问助手

- 入口：商品分析页。
- 会话边界：userId + productId + analysisId + conversationId。
- 数据：商品事实、评分明细、当前分析证据。
- 回答必须引用 evidenceId；证据不足时明确拒绝推断。
- 与主页 AI 客服使用不同 Prompt 和 Redis key namespace。

## 11. 目标接口契约

### 11.1 搜索

~~~http
POST /api/v1/product/search
Authorization: Bearer ...
Content-Type: application/json
~~~

~~~json
{
  "keyword": "500元以内的日常跑步鞋",
  "budget": 500
}
~~~

响应核心：

~~~json
{
  "queryId": "q_...",
  "list": [
    {
      "productId": 75,
      "name": "特步 氢风6.0 跑步鞋",
      "image": null,
      "tag": "预算内选择",
      "matchReasons": ["跑鞋分类匹配", "最低价在预算内"],
      "platforms": [
        {
          "platform": "京东",
          "shopName": "...",
          "price": 249,
          "updatedAt": "..."
        }
      ]
    }
  ]
}
~~~

删除字段：userId、gender。用户身份来自 JWT。

### 11.2 分析

~~~http
POST /api/v1/product/{productId}/analysis/stream
Authorization: Bearer ...
Content-Type: application/json
Accept: text/event-stream
~~~

~~~json
{
  "queryId": "q_...",
  "budget": 500
}
~~~

兼容同步接口：

~~~http
POST /api/v1/product/{productId}/analysis
~~~

旧 /product/analyze 和 /product/analyze/sync 在迁移期标记 deprecated，完成前端切换后删除 list 形请求。

### 11.3 收藏

~~~http
POST /api/v1/favorite
~~~

~~~json
{
  "productId": 75
}
~~~

后端从 Token 获取 userId，并从 MySQL 生成名称、图片、最低价和平台报价快照，不接受客户端覆盖事实字段。

## 12. 测试与 AI 评测

### 12.1 自动化测试层次

| 层次 | 工具建议 | 核心场景 |
| --- | --- | --- |
| Java 单元测试 | JUnit 5、Mockito | 查询清洗、RRF、预算策略、评分、缓存键、输出校验 |
| Controller 契约 | MockMvc、JSON Schema/OpenAPI | 字段、状态码、鉴权、错误响应 |
| 数据集成 | Testcontainers MySQL + Redis Stack | 种子导入、幂等建索引、检索回查、收藏外键 |
| 模型适配 | WireMock/MockWebServer | DashScope 超时、限流、坏 JSON、流中断 |
| 前端组件 | Vitest、Testing Library | 搜索状态、SSE 事件、降级展示 |
| 浏览器 E2E | Playwright | 登录、搜索、分析、收藏、历史、反馈 |
| Docker 冒烟 | 脚本 + Apifox/Newman | 一键启动后的主链路 |

Apifox 保留为人工探索与验收工具，但不替代可重复的自动测试。

### 12.2 检索评测集

建立 30-50 条版本化查询，覆盖：

- 精确型号：Nike Dunk、iPhone 15 Pro Max。
- 品类泛搜：跑步、降噪耳机、家用清洁。
- 同义词：跑步鞋/跑鞋。
- 预算内与全超预算。
- 无结果、错别字、长自然语言。
- 品牌 + 用途 + 价格组合。
- 不应受性别影响的手机、家电等查询。

每条记录：

- query。
- budget。
- relevantProductIds。
- 必须出现/不得出现的商品。
- 说明与标注人。

指标：

- Recall@3。
- MRR。
- NDCG@3。
- 无关结果率。
- 零结果率。
- 结果稳定性。

### 12.3 分析评测

- 评分确定性：相同输入与版本得到相同分数。
- 证据忠实度：分析中的事实都能映射到 evidenceId。
- 法条引用正确率。
- 结构化输出成功率。
- 无数据时是否明确说明缺口。
- 模型超时/限流时是否返回程序评分降级。
- Prompt 注入与恶意商品描述防护。

### 12.4 性能验收

统一在本地 Docker、同一网络和同一数据集上运行 30 次，先记录当前基线，再验收：

| 指标 | 目标 |
| --- | ---: |
| 搜索缓存命中 P95 | <= 200ms |
| 搜索冷路径 P95 | <= 1.5s |
| 搜索生成式模型调用 | 0 |
| 分析 score/evidence 事件 P95 | <= 500ms |
| AI 首个 delta P95 | <= 3s |
| 结构化或降级可展示率 | 100% |
| Recall@3、MRR | 高于当前向量方案基线 |

若供应商网络使绝对目标不合理，必须保留前后对比、分阶段耗时和原因，不得只提高前端超时。

## 13. 可观测性

为每次请求生成 traceId，并在搜索返回 queryId、分析返回 analysisId。记录以下阶段，不记录敏感正文：

- cache lookup。
- query normalize。
- embedding。
- dense retrieval。
- lexical retrieval。
- fusion/rerank。
- MySQL hydrate。
- scoring。
- evidence retrieval。
- LLM first token / total。
- input/output tokens、model、promptVersion。
- validation、fallback、cache hit。

引入 Actuator + Micrometer。至少提供：

- 搜索和分析 P50/P95。
- 缓存命中率。
- Embedding/LLM 调用成功率与错误类型。
- 结构化输出修复率。
- 降级率。
- 索引商品数量、失败数量和版本。

## 14. README 与公开表述

当前可以真实宣称：

- Next.js + Spring Boot 前后端系统。
- 手机验证码登录自动注册、账号密码登录。
- Redis Vector Store 语义商品检索。
- DashScope Embedding 与生成模型。
- 商品平台价格快照。
- AI 深度消费分析页面。
- 收藏、搜索历史、反馈和 AI 客服。
- Docker 化结构。

必须标注：

- 商品和价格是离线演示数据。
- 当前没有实时爬虫和实时比价。
- 当前没有图片/视频宣传分析。
- 当前没有价格预警、评论分析、维权文书生成。
- Kafka 不在当前技术栈。

## 15. 分阶段实施路线

### P0：稳定、安全、真实闭环，预计 2-4 人日

- 轮换密钥、外置配置、停止跟踪 .env。
- 修复 Actuator 健康检查与容器内外 API 地址。
- 添加 Maven Wrapper，统一 pnpm 和 Docker 构建。
- 将 75 条种子商品导入 MySQL。
- 搜索返回真实 productId；收藏和分析只信任服务端事实。
- 修复 JWT 身份来源、密码哈希和短信自动注册密码状态。
- 隔离/删除 Mock、测试 Token、api-test、无效注册入口。
- 完成 Docker 主流程冒烟。

完成标准：全新机器按文档启动后，可完成登录 -> 搜索 -> 收藏 -> 分析 -> 历史/反馈，且仓库不含有效密钥。

### P1：检索工程化，预计 4-7 人日

- 一商品一 Document。
- MySQL 幂等同步到 Redis Vector Store。
- 查询规范化、关键词召回、向量召回、RRF 和业务重排。
- 移除搜索 qwen3-max 调用和 gender 污染。
- 版本化缓存与分阶段耗时。
- 建立第一版检索评测集和基线。

完成标准：搜索冷路径满足性能目标，Recall@3/MRR 高于旧方案，结果字段全部来自 MySQL。

### P2：证据增强分析，预计 5-8 人日

- 程序评分引擎与评分版本。
- 商品、风险规则、法规知识库。
- 无记忆 analysisClient、Schema 校验、一次修复和降级。
- 类型化 SSE 与同步兼容接口。
- 启用 product_ai_analysis 持久化。
- 主页 AI 客服与分析页证据追问助手分离。

完成标准：同输入分数稳定，所有事实可引用，模型失败仍展示可用结果。

### P3：测试、可观测与展示，预计 4-7 人日

- 单元、契约、Testcontainers、模型桩、前端和 Playwright。
- CI 执行离线测试与构建。
- Actuator/Micrometer 指标。
- 架构图、指标对比、3-5 分钟演示视频。
- README 按已完成阶段更新，补充真实截图和测试结果。

### P4：多模态路线，单独立项

> [!IMPORTANT]
> 多模态拆成两条路线，不得混称。

1. 图片搜商品：图片 Embedding -> 多模态向量召回 -> 回查商品与报价。它与当前检索最接近，是优先扩展。
2. 图片/视频宣传风险分析：OCR、视觉理解、视频抽帧、ASR、证据对齐和法规检索。它是重要研究项，但当前未实现，需独立数据集和评测。

视频任务使用异步 worker；是否使用 WebSocket 由双向控制需求决定。该阶段不以爬取淘宝等平台作为前置条件，可继续使用获得授权的离线数据集。

## 16. 实习项目展示建议

### 16.1 3-5 分钟演示脚本

1. 短信登录，说明未注册手机号自动注册。
2. 搜索“500 元以内日常跑步鞋”。
3. 展示关键词 + 向量双路召回、匹配理由和平台价格快照。
4. 点击商品，理购值先出现，AI 解读随后流式生成。
5. 展开证据与数据缺口，继续追问“为什么扣分”。
6. 收藏商品，展示历史和反馈。
7. 展示性能面板或评测报告，对比旧链路与新链路。

### 16.2 面试时应重点讲

- 为什么商品事实放 MySQL、向量只做派生索引。
- 为什么当前不是 Cross-Encoder，Bi-Encoder 与 Reranker 的职责差异。
- 为什么从搜索链路移除生成模型。
- 如何用混合召回、RRF、业务重排和离线评测提升质量。
- 为什么理购值由程序计算、模型只解释。
- 如何处理模型超时、坏 JSON、证据不足和缓存失效。
- 为什么当前不用 Kafka、WebSocket 和本地 Reranker。

### 16.3 简历表述示例

> 设计并实现基于 Spring AI、DashScope Embedding 与 Redis Vector Store 的商品语义检索，使用 MySQL 作为商品事实源，构建关键词/向量双路召回、RRF 融合和预算感知重排；将搜索冷路径中的生成式模型调用降为 0，并通过版本化评测集跟踪 Recall@3、MRR 与 P95 延迟。

> 构建可解释个人消费决策链路，由确定性评分引擎生成理购值，大模型基于商品与法规证据输出结构化解读；通过 SSE、Schema 校验、缓存和降级保证模型超时或格式异常时仍可返回可用结果。

只有对应阶段实际完成并有测试/指标后，才将示例改成简历完成时态。

## 17. 第一批实施清单

按依赖顺序执行：

1. 轮换所有已暴露凭据。
2. 完成配置外置、健康检查和同源 API 代理。
3. 修复短信自动注册密码状态、密码哈希和身份来源。
4. 导入商品事实并贯通真实 productId。
5. 删除搜索生成模型调用，先建立确定性搜索基线。
6. 实现一商品一文档和幂等索引同步。
7. 加入混合召回、业务重排和检索评测。
8. 实现程序评分、证据库和分析输出校验。
9. 接入类型化 SSE 与两类聊天。
10. 补齐自动测试、指标、README 结果和演示材料。

该顺序不建议颠倒。先加 Cross-Encoder、多模态或新业务功能，会把当前数据、身份和部署问题继续带入更复杂链路。
## 18. 搜索缓存与语义缓存补充决策

经当前项目规模和实际链路评估，商品搜索暂不实现“历史用户问题语义缓存”。当前代码只缓存规范化 query 对应的关键词/向量/RRF 候选 ID 和分数，不缓存整页商品响应；继续使用关键词召回、商品向量召回、RRF 和业务重排。语义缓存的实现范围收敛为大模型深度分析。

搜索缓存必须区分“精确文本缓存”和“语义缓存”，不能把两者混为一个字符串 Key。

### 18.1 商品搜索缓存边界

```text
当前用户问题
  |
  +--> 规范化文本 Key 查询候选缓存
  |       |
  |       +--> 命中：跳过两路召回和 RRF，预算继续进入业务重排
  |
  +--> 未命中：执行关键词召回、商品向量召回、RRF、业务重排和 MySQL 回查
                  |
                  +--> 保存 RRF 候选 ID 和分数缓存
```

候选缓存不需要生成当前问题向量；Key 只绑定规范化 query、indexVersion、retrievalVersion 和 query hash，不绑定预算，因为预算在缓存命中后仍由业务重排计算。商品搜索暂不增加独立的历史问题向量索引。

### 18.2 搜索精确缓存

候选缓存用于低成本复用完全相同 query 的召回和 RRF 结果：

```text
leego:search:candidates:v1:{indexVersion}:{retrievalVersion}:{queryHash}
```

候选缓存使用规范化问题、`indexVersion`、`retrievalVersion` 和 query hash 组成 Key。预算是业务重排条件，不作为语义相似度阈值的替代品，因此不同预算可以复用同一份召回候选。

### 18.3 Top3 快照与事实新鲜度

候选缓存只保存 productId 和 RRF 分数，默认 TTL 为 300 秒；不保存商品名称、图片、标签或平台报价快照。业务重排和 MySQL 回查仍在每次请求执行，因此预算和报价快照可以实时生效。

缓存内容不得包含用户专属的 `queryId`、`userId` 或分析会话 ID。每次请求都生成新的 `queryId`，缓存命中也必须保存当前用户的搜索历史。

### 18.4 AI 深度分析语义缓存

语义缓存只用于深度分析的大模型调用。分析接口应先查询 `product_ai_analysis` 是否存在可复用的有效分析，未命中时才调用模型并写回 MySQL。

仅使用 `productId` 查询不足以判断分析是否可复用。分析结果还需要匹配预算、问题上下文（或当前 `queryId`）、用户边界（如有个性化）、模型、Prompt 版本和评分版本。`queryId` 用于关联本次搜索和审计；用于跨请求复用时，应使用稳定的上下文哈希和版本字段。

`product_ai_analysis` 是需要审计和复现的持久化结果。Redis 语义缓存可以保存“分析请求向量 -> analysisId”，命中后回查 MySQL 获取最终分析内容；分析缓存必须包含商品内容版本、预算、上下文、模型、Prompt 版本和评分版本。Redis 只保存短期分析缓存和 SSE 临时状态，MySQL 保存最终 AI 分析结果。
