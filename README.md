# LeeGo | AI 理购

基于混合检索与证据增强分析的 AI 商品搜索和个人消费决策系统。

> [!IMPORTANT]
> 当前仓库是参加计算机设计大赛期间形成的可运行功能演示版，正在向可测试、可解释、适合作为实习项目展示的工程项目收敛。商品和平台报价目前来自离线演示数据，不是实时电商数据。

![商品分析页演示截图](docs/images/analysis-demo.png)

*当前分析页截图：页面中的评分、风险提示和自然语言分析属于演示链路输出，不应被理解为经过完整数据集验证的商品质量或法律结论。*

## 项目做什么

LeeGo 面向“想买什么、是否值得买、有哪些信息缺口”的消费决策场景，提供：

- 短信验证码登录：按业务设计，未注册手机号登录时自动创建账户；账号密码登录只面向已建立密码的账户。
- 商品关键词/语义搜索、预算筛选、平台报价快照和搜索历史。
- 商品深度分析、理购值展示、收藏、反馈和聊天入口。
- Spring Boot 后端、Next.js 前端、MySQL 商品与用户数据、Redis 缓存/向量索引，以及 DashScope Embedding/生成模型接入。
- Docker Compose 部署结构，便于本地演示和后续补齐自动化验收。

这里的“理购值”应理解为“在当前查询、预算和证据下的个人购买适配建议”，不是客观质量分、违法概率或法律裁决。

## 当前 AI/RAG 链路

当前代码的真实链路大致是：

```text
搜索词 + 预算
    -> 查询规范化
    -> MySQL FULLTEXT 关键词召回（topK=20）
    -> DashScope Embedding + Redis Vector Store 向量召回（topK=20，阈值默认 0.68）
    -> RRF 融合去重
    -> 词法相关性过滤或无词法命中时的相对 RRF 阈值过滤
    -> 预算/信息完整度/搜索热度业务重排
    -> MySQL 回查商品与平台报价快照
    -> 分页返回搜索结果
    -> 点击分析后再次调用生成模型
```

它使用的是 Embedding 模型的 Bi-Encoder/Dual-Encoder 召回，不是 Cross-Encoder；当前也没有单独的模型 Reranker，排序由程序化业务重排完成。搜索阶段不调用生成式模型，向量召回失败时会隔离并保留关键词路结果。当前 RAG 主要问题是：

- 商品和平台报价仍是离线演示快照，不是实时电商数据。
- 关键词召回依赖 MySQL FULLTEXT/n-gram，单字查询使用 `LIKE` 兜底，仍需继续扩充评测集。
- 向量召回失败时会降级，但向量模型或 Redis 的异常仍会降低语义召回覆盖率。
- 目前商品详情、图片、法规知识和可引用证据不足，模型不能可靠推断耐用性、市场占有率或法律责任。

搜索链路是“关键词召回 + 向量召回 + RRF 融合 + 可解释业务重排”，搜索阶段不调用生成式模型；点击分析后由程序计算分数，再让模型基于商品事实、规则和证据生成解释。

## 架构概览

```mermaid
flowchart LR
    U[用户] --> FE[Next.js 前端]
    FE --> API[Spring Boot API]
    API --> DB[(MySQL\n用户/商品/平台报价/历史)]
    API --> Redis[(Redis\n缓存/向量索引/聊天记忆)]
    API --> Emb[DashScope\ntext-embedding-v4]
    API --> LLM[DashScope\n生成模型]
    DB --> Sync[商品事实到向量索引的幂等同步]
    Sync --> Redis
```

### 主要目录

| 目录 | 作用 |
| --- | --- |
| `leego-client` | Next.js 页面、API 代理和前端状态 |
| `leego-parent/leego-server` | Controller、Service、Mapper 和业务编排 |
| `leego-parent/leego-pojo` | Entity、DTO、VO |
| `leego-parent/leego-AI` | DashScope、Embedding、Redis Vector Store、聊天记忆 |
| `leego-parent/leego-common` | JWT、统一响应、异常和基础配置 |
| `leego-parent/leego-web` | Spring Boot 启动模块和配置 |
| `docs` | 整改方案、领域词汇和架构决策记录 |

## 本地运行

推荐使用 Docker Compose。先检查 Compose 配置：

```powershell
docker compose config --quiet
docker compose up --build
```

默认入口（本地开发 profile）：

- 前端：`http://localhost:3000`
- 后端：`http://localhost:8081`
- MySQL：`localhost:3308`
- Redis：`localhost:6380`

启动前请通过环境变量或本地未提交配置提供数据库、Redis 和 DashScope 凭据。不要继续使用仓库中已经暴露过的密钥；公开仓库前必须轮换它们并清理 Git 历史。

截至 2026-08-06，后端 `leego-server` 已通过 Maven 编译，搜索接口已用本地 JWT 账号完成真实请求验证；完整 Docker 重建和前端自动化验收仍需单独执行。

## 明确的边界

以下能力是竞赛策划或后续路线，不是当前已实现能力：

- Kafka、自动爬虫和实时多平台比价。
- 实时价格趋势、价格预警和假促销识别。
- 评论情感/刷单分析和商家画像。
- 图片/视频虚假宣传分析。
- 自动生成 12315 或平台维权材料。

其中，**图片搜商品**是优先级较高的 AI 扩展方向；**图片/视频宣传风险分析**是另一条重要但独立的研究路线，需要 OCR、视觉理解、视频抽帧、ASR、证据对齐和专门评测集，不能与当前文本商品搜索混称。

## 未来扩展：WebSocket

当前 VIP 追问采用“一次提问对应一次 HTTP POST + SSE 响应流”的方式。用户消息先写入 MySQL，服务端再通过 `status`、`text_delta`、`done` 和 `error` 事件流式返回模型回复；MySQL 是会话和消息的业务事实源，SSE 只负责本轮生成过程的实时传输。

现阶段不引入 WebSocket。当前交互主要是客户端提交问题、服务端单向流式回答，SSE 能直接沿用 JWT、HTTP 网关、超时和错误处理，部署与断线恢复成本更低。

当系统出现以下需求时，再考虑将“发送消息与生成过程”扩展为 WebSocket：

- 用户需要随时取消、暂停或继续模型生成。
- 同一页面需要并行运行多个 Agent 或长时间工具任务，并持续推送独立进度。
- 价格变化、分析完成等事件需要由服务端主动通知在线用户。
- 引入实时人工客服、多人会话或其他高频双向交互。

未来采用 WebSocket 时，仍保留 REST 接口负责会话创建、权限检查和历史分页，仍以 MySQL 消息记录为事实源。WebSocket 只承载实时双向事件，并补充 `clientRequestId` 幂等、`messageId`、事件序号、确认机制、心跳、重连补偿和 JWT 重新鉴权。多实例部署还需要通过 Redis Pub/Sub 或消息队列完成连接节点之间的事件路由，不能把单个 WebSocket 连接视为可靠存储。

## 面向实习展示的改造顺序

| 阶段 | 重点 | 状态 |
| --- | --- | --- |
| P0 | 密钥与鉴权、健康检查、商品真实 ID、Docker 主流程 | 已完成 |
| P1 | MySQL 事实源、一商品一向量文档、混合召回、RRF、业务重排 | 已完成（持续优化） |
| P2 | 程序化理购值、证据 RAG、Schema 校验、SSE、模型降级 | 待完成 |
| P3 | 单元/契约/Testcontainers/前端/Playwright 测试、指标和 CI | 待完成 |
| P4 | 图片搜商品；图片/视频宣传风险分析单独立项 | 未实现路线 |

第一批工作不建议从 Cross-Encoder 或多模态开始，而应先打通“登录 -> 搜索 -> 收藏 -> 分析 -> 历史/反馈”的真实闭环，再用离线评测证明 Recall@3、MRR 和 P95 延迟的改进。

## 文档

- [项目整改与 AI/RAG 升级方案](docs/项目整改与AI-RAG升级方案.md)：问题清单、代码位置、性能瓶颈、接口契约、测试和分阶段实施计划。
- [领域词汇表](CONTEXT.md)：商品、平台报价、理购值、证据置信度等术语的统一定义。
- [ADR-0001：MySQL 作为商品事实源](docs/adr/0001-mysql-product-source-and-derived-vector-index.md)
- [ADR-0002：混合检索与证据增强分析](docs/adr/0002-hybrid-retrieval-and-grounded-analysis.md)
- [部署说明](DEPLOYMENT.md)
- [快速启动说明](README_快速启动.md)

## 面试时如何诚实地讲

可以重点讲清楚：当前版本为什么不是 Cross-Encoder、Embedding 召回和重排模型的区别、为什么商品事实应放在 MySQL、为什么搜索阶段应移除生成模型，以及模型输出如何通过证据、Schema 校验和降级机制变得可控。

在 P0-P3 真正完成并有测试指标之前，不要把“实时爬虫、多模态识别、价格预警、评论分析、自动维权”写成项目现状或简历完成时态。
