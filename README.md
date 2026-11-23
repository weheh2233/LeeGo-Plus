# LeeGo | AI 理购

基于混合检索、证据增强分析与受控 Agent 的商品搜索和个人消费决策系统。

> [!IMPORTANT]
> 当前仓库是可运行的功能演示版，正在向可测试、可解释、适合作为实习项目展示的工程项目收敛。商品和平台报价来自离线演示数据，不是实时电商数据。

![img.png](docs/images/img.png)
![img_1.png](docs/images/img_1.png)
![img3.png](docs/images/img3.png)
![img4.png](docs/images/img4.png)
*页面中的评分、风险提示和自然语言分析属于演示链路输出，不应被理解为经过完整数据集验证的商品质量或法律结论。*

## 项目做什么

LeeGo 面向“想买什么、是否值得买、有哪些信息缺口”的消费决策场景：

- 短信验证码登录，未注册手机号登录时自动创建账户。
- 商品关键词/语义搜索、预算筛选、平台报价快照和搜索历史。
- 商品深度分析、理购值展示、收藏、反馈。
- VIP 追问会话：解释当前分析、收集换购条件、检索真实候选并展示推荐卡片。
- Spring Boot 后端、Next.js 前端、MySQL 事实源、Redis 缓存/向量索引/聊天记忆、Elasticsearch 关键词检索。
- Docker Compose 一键启动，便于本地演示和后续补齐自动化验收。

这里的“理购值”是**当前查询、预算和证据下的个人购买适配建议**，不是客观质量分、违法概率或法律裁决。

## 技术栈

| 层 | 技术 |
| --- | --- |
| 前端 | Next.js、React、TypeScript、Tailwind CSS |
| 后端 | Java 21、Spring Boot、Spring AI、MyBatis |
| 存储 | MySQL 8、Redis Stack、Elasticsearch 8 |
| 模型 | DashScope OpenAI 兼容接口：Qwen / DeepSeek 生成模型，`text-embedding-v4` Embedding |
| 部署 | Docker Compose、Next.js 容器、Spring Boot 容器 |

## 架构概览

```mermaid
flowchart LR
    U[用户] --> FE[Next.js 前端]
    FE --> API[Spring Boot API]

    API --> DB[(MySQL\n用户/商品/报价/分析/会话)]
    API --> ES[(Elasticsearch\nBM25 关键词索引)]
    API --> Redis[(Redis\n缓存/向量索引/聊天记忆)]

    API --> Emb[DashScope\ntext-embedding-v4]
    API --> LLM[OpenAI 兼容模型\nQwen / DeepSeek]

    DB --> Sync[商品事实同步]
    Sync --> ES
    Sync --> Redis
```

### 模块结构

| 目录 | 作用 |
| --- | --- |
| `leego-client` | Next.js 项目，页面源码在 `leego-client/frontend` |
| `leego-parent/leego-server` | Controller、Service、Mapper、AI 编排与 Agent 工具 |
| `leego-parent/leego-pojo` | Entity、DTO、VO |
| `leego-parent/leego-common` | JWT、统一响应、异常处理、基础配置 |
| `leego-parent/leego-web` | Spring Boot 启动模块与配置 |
| `leego-parent/docker.mysql.init` | MySQL 初始化脚本 |
| `docs` | ADR、设计文档与实施计划 |

## 搜索与 RAG 链路

```text
搜索词 + 预算
    -> 查询规范化
    -> Elasticsearch BM25 关键词召回
    -> text-embedding-v4 + Redis Vector Store 向量召回
    -> RRF 融合去重
    -> 词法相关性过滤；无词法命中时使用相对 RRF 阈值
    -> 预算 / 信息完整度 / 搜索热度业务重排
    -> MySQL 回查商品与平台报价快照
    -> 分页返回
```

- 检索模式可通过 `leego.rag.retrieval.mode` 切换：`hybrid`（默认）、`keyword`、`vector`，主要用于消融实验和故障排查。
- 搜索阶段不调用生成式模型；点击分析后才进入 Agent 链路。
- 当前使用 Embedding 召回，没有单独的 Cross-Encoder 或模型 Reranker，排序由程序化业务重排完成。
- 向量召回失败时会降级并保留关键词结果。

## 商品深度分析

```text
商品事实 + 搜索意图 + 预算
    -> 服务端计算 U/M/W、K 和理购值
    -> Agent 按需调用 searchEvidence 核验证据
    -> Agent 调用 calculateLigouValue 使用服务端受控计算
    -> 模型输出结构化分析报告
    -> 持久化到 product_ai_analysis
```

- 价格、预算、权重、K 和最终分数由服务端控制，模型只提交分项评分。
- 用户没有预算时，前端会在分析前提示补充；选择继续则进入 `NO_BUDGET`，不计算理购值和等级。
- 分析结果按商品、查询、预算档位和版本共享；用户未填预算时使用 `NO_BUDGET` 档位。
- 报告包含摘要、风险、替代方案、法律提示、评分明细、实际采用的证据 ID 和资料缺口。
- 证据最多检索两次，只允许引用本次返回的 `evidenceId`。

## VIP 追问会话

VIP 用户在深度分析后可以继续追问或寻找替代商品。这条链路的核心是：

> **模型只提议，后端做裁判。**

- 模型只能提交结构化意图和推荐条件补丁；会话状态、轮次和推荐数量由后端状态机计算。
- 分析结果（artifact）按商品、查询、预算档位和版本共享，`analysisId` 不绑定用户；用户个性化由 `analysis_session` 持有。
- 单轮修改先写入内存中的 `TurnContext`，模型流结束后用 `TurnSnapshot` 比对数据库基线并原子提交。
- 推荐商品的 `productId` 必须来自本轮检索白名单；商品名称、图片、价格由后端事实重新组装。
- 追问证据只允许引用本轮 `SearchEvidence` 返回的 ID，并强制调用 `RecordUsedEvidence` 登记。
- `clientRequestId` + 数据库唯一索引保证断线重连不会重复生成。
- 工具调用摘要按顺序保存为 JSON 数组，便于还原单轮决策链。

状态流转：

```text
ANALYSIS_QA
    -> RECOMMENDATION_COLLECTING
    -> RECOMMENDATION_READY
    -> RECOMMENDATION_PRESENTED
```

会话事实存储在 MySQL；Redis 只保存最近 20 条短期记忆，丢失后可从 MySQL 已完成消息回填。

## 本地运行

推荐使用 Docker Compose。

```bash
cp .env.example .env
# 必填：MYSQL_ROOT_PASSWORD、REDIS_PASSWORD、DASHSCOPE_API_KEY
docker compose up -d --build
```

默认入口：

| 服务 | 地址 |
| --- | --- |
| 前端 | `http://localhost:3000` |
| 后端 | `http://localhost:8080` |
| MySQL | `localhost:3307` |
| Redis | `localhost:6379` |
| Elasticsearch | `localhost:9200` |

启动前通过 `.env` 或系统环境变量提供凭据。不要把真实 Key 提交到仓库；公开仓库前必须轮换已暴露的密钥。

不使用 Docker 时，也可以分别启动 MySQL、Redis、Elasticsearch 和后端，再在 `leego-client` 下启动前端。具体端口和连接配置见 `leego-parent/leego-web/src/main/resources/application.yml`。

## 模型配置

模型在 `application.yml` 中配置，走 DashScope 的 OpenAI 兼容接口：

| 链路 | 配置项 | 当前模型 |
| --- | --- | --- |
| 首页聊天 | `leego.ai.home-chat.model` | `qwen3.7-flash` |
| 商品深度分析 + VIP 追问 | `leego.ai.analysis.model` | `deepseek-v4.1-flash-1017` |
| Embedding | `spring.ai.dashscope.embedding.options.model` | `text-embedding-v4` |

模型切换后，需要重新验证两条链路：

1. VIP 追问：运行 `AnalysisSessionEvalTest`。
2. 商品深度分析：确认模型支持工具调用和 `.entity()` 结构化输出。

## 测试与评测

单元测试：

```bash
mvn -pl leego-server -am test
```

VIP 追问护栏评测使用真实模型 + Mock 检索，默认被 surefire 的 `eval` 分组排除：

```bash
LEEGO_AI_ANALYSIS_MODELS=deepseek-v4.1-flash-1017 \
mvn -pl leego-server -am test \
    -Dtest=AnalysisSessionEvalTest \
    -Dtest.excluded.groups= \
    -Dsurefire.failIfNoSpecifiedTests=false
```

评测覆盖普通问答、首轮强制追问、推荐白名单、空候选不编造、第三轮强制检索、意图不确定和证据链路。结果输出到 `leego-server/target/session-eval-report.md`。

**最近一次基线**：2026-10-23，`deepseek-v4-flash-0731`，7/7 通过（temperature 0.0，单轮用例，预置状态）。

## 当前边界

以下能力是后续路线，不是当前已实现能力：

- Kafka、自动爬虫和实时多平台比价。
- 实时价格趋势、价格预警和假促销识别。
- 评论情感/刷单分析和商家画像。
- 图片/视频虚假宣传分析。
- 自动生成 12315 或平台维权材料。

商品和平台报价是离线演示快照；模型不能可靠推断耐用性、市场占有率或法律责任。图片搜商品是优先级较高的扩展方向，但需要独立的视觉与评测链路，不能与文本检索混称。

## 为什么用 SSE，不引入 WebSocket

当前 VIP 追问是“一次提问对应一次 HTTP POST + SSE 响应流”：用户消息先写 MySQL，服务端通过 `status`、`text_delta`、`done`、`error` 事件流式返回。MySQL 是事实源，SSE 只负责本轮生成过程的实时传输。

现阶段不引入 WebSocket，因为交互主要是客户端提交问题、服务端单向流式回答，SSE 能直接沿用 JWT、HTTP 网关、超时和错误处理。

当出现随时取消/暂停生成、多 Agent 并行进度、服务端主动通知或实时人工客服时，再考虑 WebSocket。届时仍保留 REST 负责会话创建、权限和历史分页，WebSocket 只承载实时双向事件，并补充 `clientRequestId` 幂等、事件序号、确认、心跳、重连补偿和多实例路由。

## 代码质量与已知问题

- 包结构：`analysis` 已按 `agent` / `scoring` / `support` 拆分；`analysis.session` 按 `agent` / `message` / `recommendation` / `state` 拆分。
- 已知重构项：`AnalysisSessionServiceImpl` 约 880 行，混合了幂等、SSE、重试、Redis 记忆和 Prompt 拼装，计划后续拆分。详见 [疑难点记录](疑难点记录.md)。
- 部分 session 内部协作类仍在 `service/impl`，计划迁入 `analysis.session`。
- `leego-client/frontend/src/app/analyze/page.tsx` 目前有一处临时 `@ts-ignore`，待修复类型问题后移除。

## 文档

- [技术亮点](技术亮点.md)：会话状态机、快照提交、白名单、幂等与评测设计。
- [疑难点记录](疑难点记录.md)：轮次语义、事务边界、重试隔离、已知重构项。
- [领域词汇表](CONTEXT.md)：商品、平台报价、理购值、证据置信度等术语。
- [ADR-0001：MySQL 作为商品事实源](docs/adr/0001-mysql-product-source-and-derived-vector-index.md)
- [ADR-0002：混合检索与证据增强分析](docs/adr/0002-hybrid-retrieval-and-grounded-analysis.md)
- [部署说明](DEPLOYMENT.md)
- [快速启动说明](README_快速启动.md)（较早版本，端口以本文为准）
- [项目整改与 AI/RAG 升级方案](docs/过期/项目整改与AI-RAG升级方案.md)

## 面试时如何诚实地讲

可以重点讲清楚：

- 为什么搜索阶段不调用生成模型，以及 Embedding 召回、RRF 和业务重排的边界。
- 为什么商品事实必须放在 MySQL，Redis 只做缓存和短期记忆。
- 为什么 Agent 只能提议、后端必须做裁判，以及状态机、快照 CAS、白名单和幂等如何落地。
- 如何用真实模型 + Mock 检索的评测集验证护栏，而不是只证明“代码里写了规则”。

不要把“实时爬虫、多模态识别、价格预警、评论分析、自动维权”写成项目现状或简历完成时态。
