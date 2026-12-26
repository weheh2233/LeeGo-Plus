# LeeGo · AI 理购

基于混合检索、证据增强分析与受控 Agent 的商品搜索和消费决策系统。

> [!NOTE]
> LeeGo 是一个可运行、可部署的个人/小团队项目版本。默认商品与平台报价来自离线演示数据，不是实时电商数据；“理购值”表示当前查询、预算和证据下的购买适配建议，不是客观质量分、违法概率或法律结论。

<p align="center">
  <img src="docs/images/img.png" alt="LeeGo 搜索首页" width="49%" />
  <img src="docs/images/analysis-demo.png" alt="LeeGo 商品深度分析" width="49%" />
</p>

## 项目定位

LeeGo 面向“想买什么、是否值得买、还有哪些信息缺口”的消费决策场景。项目重点不只是把大模型接到页面上，而是把可靠性分成三层：

1. **商品事实**以 MySQL 为准，关键词索引和向量索引都是可重建的派生数据。
2. **模型调用**受到服务端评分、工具白名单、会话状态机和幂等约束。
3. **运行过程**通过 Docker Compose 部署，并为模型调用、证据检索、JSON 修复和总耗时保留可观测日志。

## 核心功能

### 商品搜索

- 关键词与语义双路召回：Elasticsearch BM25 + Redis Vector Store。
- `text-embedding-v4` 生成向量，混合模式默认并行召回。
- RRF 融合、词法过滤、预算筛选、业务重排和分页返回。
- 支持搜索历史、商品浏览历史、收藏和平台报价快照展示。
- 支持 `hybrid`、`keyword`、`vector` 三种检索模式，便于消融实验和故障排查。

### 商品深度分析

- 基于商品事实、搜索意图、预算和证据语料生成结构化分析报告。
- 服务端计算 U/M/W、K 和理购值；模型只提交结构化评分，不直接控制最终分数。
- Agent 可按需调用证据检索工具，报告只能引用本轮返回的 `evidenceId`。
- 支持 SSE 流式分析、结果持久化、分析历史和共享缓存。
- 对模型输出做 JSON 解析、校验、修复与必要的重试。

### VIP 追问与推荐

- 分析后继续追问，支持收集换购条件、检索候选和展示推荐卡片。
- 模型只提议意图与推荐条件补丁，状态机和轮次由后端决定。
- 推荐商品必须来自本轮检索白名单，商品名称、图片和价格由后端事实重新组装。
- `clientRequestId` 与数据库唯一约束避免断线重连重复生成。
- MySQL 保存会话事实，Redis 保存短期聊天记忆；Redis 记忆丢失后可从 MySQL 回填。

### 工程化能力

- JWT 登录、验证码登录、首次设置密码、用户/VIP/管理员权限边界。
- Docker Compose 一键启动后端、前端、Nginx、MySQL、Redis Stack 和 Elasticsearch。
- MySQL 定时逻辑备份并保留最近若干天，备份写入 `./backups/mysql`。
- Redis 镜像固定版本，避免自动升级改变向量索引行为。
- 可选 Nginx HTTPS 配置，支持 Let's Encrypt 证书挂载和域名跳转。
- 后端日志包含 `traceId`，记录模型耗时、prompt/completion/total token、JSON 修复调用、证据检索、解析修复和链路总耗时。

## 系统架构

```mermaid
flowchart LR
    U[浏览器] --> N[Nginx]
    N --> FE[Next.js 前端]
    N --> API[Spring Boot API]

    API --> DB[(MySQL<br/>商品事实/用户/分析/会话)]
    API --> ES[(Elasticsearch<br/>关键词索引)]
    API --> Redis[(Redis Stack<br/>向量索引/缓存/短期记忆)]

    API --> EMB[DashScope Embedding<br/>text-embedding-v4]
    API --> LLM[OpenAI 兼容生成模型<br/>Qwen / DeepSeek]

    DB -. 商品同步 .-> ES
    DB -. 后台同步与 Embedding .-> Redis
```

MySQL 是事实源。Elasticsearch 和 Redis 中的数据都可以从 MySQL 与项目内置证据语料重新生成；生产部署时应优先备份 MySQL。

## 关键链路

### 搜索链路

```text
搜索词 + 预算
  -> 查询规范化
  -> Elasticsearch BM25 关键词召回 ┐
  -> Redis Vector Store 向量召回 ┘ 并行执行
  -> RRF 融合与去重
  -> 词法相关性过滤
  -> 预算 / 信息完整度 / 搜索热度业务重排
  -> MySQL 回查商品与平台报价
  -> 分页返回
```

- 搜索阶段不调用生成式模型；Embedding 只用于向量召回。
- 向量召回失败时保留关键词结果，并通过日志记录降级。
- Cross-Encoder 重排默认关闭；启用前需要针对数据集验证阈值和收益。

### 深度分析链路

```text
商品事实 + 搜索意图 + 预算
  -> 服务端计算评分指标
  -> Agent 按需调用证据检索
  -> 服务端受控计算理购值
  -> 模型输出结构化分析
  -> JSON 解析 / 修复 / 校验
  -> 持久化分析结果并返回 SSE 事件
```

### 可观测性

使用真实请求排查问题时，重点查看：

```bash
docker compose logs -f backend
```

日志会记录：

- 主分析模型调用耗时与 token。
- JSON 修复模型调用耗时与 token。
- 证据检索调用次数、检索耗时和返回数量。
- JSON 解析、修复和重试耗时。
- 单次深度分析总耗时。

## 技术栈

| 层 | 技术 |
| --- | --- |
| 前端 | Next.js 16、React 19、TypeScript、Tailwind CSS、Radix UI |
| 后端 | Java 21、Spring Boot 3.5、Spring AI、MyBatis |
| 存储 | MySQL 8.0、Redis Stack 7.4、Elasticsearch 8.18 + IK 分词 |
| 模型 | DashScope OpenAI 兼容接口、`qwen-flash`、`deepseek-v4.1-flash-1017`、`text-embedding-v4` |
| 网关 | Nginx，支持反向代理、SSE 关闭缓冲和 HTTPS |
| 部署 | Docker Compose、多阶段镜像构建、MySQL 定时备份 |

## 项目结构

```text
leego_web/
├─ leego-client/                         # Next.js App Router 前端
│  └─ src/app/                           # 搜索、分析、聊天、历史、收藏等页面
├─ leego-parent/
│  ├─ leego-common/                      # JWT、异常、工具类、通用配置
│  ├─ leego-pojo/                        # Entity、DTO、VO
│  ├─ leego-server/                      # Controller、Service、Mapper、Agent、RAG
│  ├─ leego-web/                         # Spring Boot 启动模块和 application.yml
│  └─ docker.mysql.init/                 # 建表与演示种子数据
├─ nginx/                                # HTTP 与可选 HTTPS 反向代理配置
├─ docs/                                 # ADR、评估记录、设计文档与截图
├─ Dockerfile.backend
├─ Dockerfile.frontend
├─ Dockerfile.elasticsearch
├─ docker-compose.yml                    # 完整本地/单机部署栈
├─ docker-compose.https.yml              # 可选 HTTPS 叠加配置
└─ .env.example                          # 环境变量模板
```

## 快速开始

### 前置条件

- Docker Engine 24+
- Docker Compose v2
- 可用的 DashScope API Key
- 建议至少 4GB 内存；完整运行 Elasticsearch、MySQL、Redis 和 Java 后端时不建议使用 2GB 内存

### 使用 Docker Compose 启动

```bash
cp .env.example .env
```

至少修改 `.env` 中的以下值：

| 变量 | 说明 |
| --- | --- |
| `MYSQL_ROOT_PASSWORD` | MySQL root 密码 |
| `REDIS_PASSWORD` | Redis 访问密码 |
| `JWT_SECRET_KEY` | JWT 签名密钥，至少 32 字节随机值 |
| `DASHSCOPE_API_KEY` | DashScope API Key，只在本地 `.env` 或环境变量中保存 |

启动：

```bash
docker compose up -d --build
docker compose ps
```

默认访问地址：

| 服务 | 默认地址 |
| --- | --- |
| 网站入口（Nginx） | `http://localhost` |
| 前端直连 | `http://localhost:3000` |
| 后端 API | `http://localhost:8080/api/v1` |
| MySQL | `localhost:3307` |
| Redis | `localhost:6379` |
| Elasticsearch | `localhost:9200` |

实际宿主机端口以 `.env` 为准。

首次启动时 MySQL 会自动执行 `01-init-schema.sql` 和 `02-seed-data.sql`。初始化脚本只在空数据卷上执行一次；已有 MySQL 数据卷不会因为修改 SQL 文件而自动重跑。仓库默认种子数据约 85 个商品，仅用于演示。

后端启动后会异步同步商品关键词索引和商品向量索引，首次启动需要等待一段时间才能使用完整搜索能力。

### 不使用 Docker 本地开发

需要本地准备 MySQL、Redis Stack、Elasticsearch，并在 `application-local.yml` 或环境变量中配置连接信息。前端在 `leego-client` 目录启动。

```bash
cd leego-client
npm ci
npm run dev
```

## 环境变量

完整变量见 `.env.example`，常用项如下：

| 变量 | 默认值 | 作用 |
| --- | --- | --- |
| `MYSQL_DATABASE` | `leego` | MySQL 数据库名 |
| `MYSQL_PORT` | `3307` | 宿主机映射的 MySQL 端口 |
| `REDIS_PORT` | `6379` | 宿主机映射的 Redis 端口 |
| `ELASTICSEARCH_PORT` | `9200` | 宿主机映射的 Elasticsearch 端口 |
| `BACKEND_PORT` | `8080` | 后端映射端口 |
| `FRONTEND_PORT` | `3000` | 前端映射端口 |
| `NGINX_PORT` | `80` | Nginx HTTP 入口端口 |
| `LEGO_CORS_ALLOWED_ORIGINS` | `http://localhost:3000` | 后端允许的浏览器来源，多个用逗号分隔 |
| `LEGO_RAG_RETRIEVAL_MODE` | `hybrid` | `hybrid` / `keyword` / `vector` |
| `MYSQL_BACKUP_INTERVAL_SECONDS` | `86400` | MySQL 定时备份间隔 |
| `MYSQL_BACKUP_RETENTION_DAYS` | `7` | MySQL 备份保留天数 |

不要提交真实 `.env`、数据库 dump、Redis RDB 或模型 API Key。若密钥曾进入 Git 历史或公开文档，应先撤销并重新生成。

## 模型配置

模型配置位于 `leego-parent/leego-web/src/main/resources/application.yml`，通过 DashScope 的 OpenAI 兼容接口访问。

| 链路 | 默认模型 | 说明 |
| --- | --- | --- |
| 首页聊天 | `qwen-flash` | 通过 `LEGO_HOME_CHAT_MODEL` 覆盖 |
| 商品深度分析 / VIP 追问 | `deepseek-v4.1-flash-1017` | 通过 `LEGO_ANALYSIS_MODEL` 覆盖 |
| Embedding | `text-embedding-v4` | 商品向量和证据向量共用 |
| 可选 Rerank | `gte-rerank-v2` | 默认关闭，通过 `LEGO_RAG_RERANK_ENABLED=true` 开启 |

更换 Embedding 模型、维度或索引版本时，需要重新生成向量索引；不要直接混用旧向量。

## 测试与构建

后端：

```bash
mvn -f leego-parent/pom.xml -pl leego-server -am test
```

前端：

```bash
cd leego-client
npm ci
npm run lint
npm run ts-check
npm run build
```

单元测试不依赖真实模型调用。涉及真实 DashScope 的分析、证据检索和追问测试需要有效 API Key，会产生模型调用费用，结果也会受模型版本影响。

## 部署与备份

单机部署推荐使用 Docker Compose：

```bash
cp .env.example .env
# 编辑 .env，填写生产密码、JWT 密钥、DashScope Key 和 CORS 域名
docker compose up -d --build
docker compose ps
```

`docker-compose.yml` 中的 `mysql-backup` 服务会定期执行逻辑备份，压缩文件写入宿主机 `./backups/mysql`。

日常更新使用：

```bash
docker compose up -d --build
```

不要在日常更新时使用：

```bash
docker compose down -v
```

该命令会删除 MySQL、Redis 和 Elasticsearch 数据卷，导致数据不可恢复。

### 可选 HTTPS

服务器已有 Let's Encrypt 证书后，可以叠加 HTTPS 配置：

```bash
docker compose \
  -f docker-compose.yml \
  -f docker-compose.https.yml \
  up -d
```

示例配置位于 `nginx/leego-https.conf`，默认域名为 `yuxiao.space`，同时配置了 `www.yuxiao.space`。部署其他域名时需要修改该文件中的域名和证书路径，并确保证书位于：

```text
/etc/letsencrypt/live/yuxiao.space/fullchain.pem
/etc/letsencrypt/live/yuxiao.space/privkey.pem
```

详细步骤见 [DEPLOYMENT.md](DEPLOYMENT.md)。

## 当前边界

以下内容是后续方向，不是当前已实现能力：

- 实时电商爬虫、Kafka 流式价格更新和多平台实时比价。
- 实时价格趋势、价格预警和假促销识别。
- 评论情感分析、刷单识别和商家画像。
- 图片/视频虚假宣传识别。
- 自动生成 12315 或平台维权材料。

当前项目还存在以下演示环境限制：

- 短信通道未接入供应商，验证码只写入 Redis 和后端日志，适合内部演示。
- 默认种子数据约 85 个商品；导入更大数据集后需要重新校验检索相关性和索引状态。
- `deepseek-v4.1-flash-1017` 等模型名称随 DashScope 账号和版本变化，部署前应先跑通真实请求。
- 分析结果和“理购值”依赖输入事实、检索证据和模型输出，不能作为法律、医疗或金融结论。

## 文档

- [DEPLOYMENT.md](DEPLOYMENT.md)：Docker 部署、备份恢复、更新和 HTTPS。
- [CONTEXT.md](CONTEXT.md)：领域术语与项目背景。
- [技术亮点.md](技术亮点.md)：检索、Agent、状态机、幂等与评测设计。
- [疑难点记录.md](疑难点记录.md)：轮次语义、事务边界、重试隔离和已知重构项。
- [ADR-0001：MySQL 作为商品事实源](docs/adr/0001-mysql-product-source-and-derived-vector-index.md)
- [ADR-0002：混合检索与证据增强分析](docs/adr/0002-hybrid-retrieval-and-grounded-analysis.md)
- [分析演示截图](docs/images/analysis-demo.png)
