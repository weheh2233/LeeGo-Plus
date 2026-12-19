# RAG 检索评测基线（2026-11-24）

## 环境

- MySQL：10,085 个商品，20,465 条平台报价
- Redis Vector：`custom-index`，10,085 条商品向量
- Elasticsearch：`product-keyword-v1`，10,085 条文档，别名 `product-keyword-read`
- Embedding：`text-embedding-v4`
- Rerank：DashScope `gte-rerank-v2`
- 商品索引版本：`product-index-v1`
- 商品检索查询集：31 条，31 条均有标注
  - 6 条 exact 使用 `qrels.jsonl`（人工/规则，productCode 定位）
  - 25 条使用 `assistant-labels.jsonl`（助手标注，436 条；大部分为每条查询 top14，q017/q020/q022/q030 已扩展到完整候选）
- 证据查询集：9 条，全部有 qrels
- 运行方式：真实 Spring 上下文 + 真实 MySQL/Redis/ES，关闭候选缓存

## 商品检索消融（rerank 关闭）

| 指标 | keyword | hybrid | vector |
|---|---:|---:|---:|
| Recall@20 (grade>=2) | 0.724 | **0.888** | 0.779 |
| nDCG@10 | 0.711 | **0.808** | 0.794 |
| MRR | 0.810 | 0.892 | **0.957** |
| Precision@10 | 0.433 | **0.497** | 0.447 |
| 已标注误召回率@10 | 0.177 | 0.106 | **0.070** |
| 预算合规@10 | 0.894 | **0.957** | 0.943 |
| Zero-result Rate | 0.000 | 0.000 | 0.000 |
| p50 延迟 | **77 ms** | 298 ms | 278 ms |
| p95 延迟 | **146 ms** | 500–700 ms（冷启动会更高） | 509 ms |

结论：

- hybrid 的 Recall@20、nDCG、P@10 最高，双路召回对 category/need 类查询价值明显；
- vector 的 MRR 和误召回率最好，但 category Recall 只有约 0.55；
- keyword 最快，但 need 类 Recall 明显不足，单独使用不够；
- hybrid 的 p50 约为 keyword 的 3.9 倍，但仍在 300ms 量级。

## 按查询类型（hybrid）

| 类型 | 查询数 | Recall@20 | nDCG@10 | MRR | 误召回@10 |
|---|---:|---:|---:|---:|---:|
| exact | 6 | 1.000 | 0.822 | 0.764 | 0.000 |
| category | 6 | 0.873 | 0.788 | 1.000 | 0.000 |
| attribute | 5 | 0.796 | 0.734 | 0.767 | 0.109 |
| need | 5 | 0.713 | 0.744 | 0.867 | 0.067 |
| synonym | 4 | 0.982 | 0.854 | 1.000 | 0.075 |
| edge | 4 | 0.981 | 0.942 | 1.000 | 0.275 |
| no_result | 1 | - | - | - | 1.000 |

## 已保留的代码改动：放宽词法硬过滤

`ProductCandidateSearchServiceImpl.businessRerank`：

- 原来只要存在词法命中，就把候选硬过滤到词法命中集合。对“中老年高钙驼奶粉”“跑步鞋”“华为荣耀10 手机壳”这类查询，商品命名和查询不是连续子串，词法命中只有 1–4 条，大量强替代品被丢掉。
- 现在当词法命中少于请求候选数时，保留完整候选集，只给词法命中加 10 分排序权重；词法命中足够多时仍然硬过滤。
- 配置：`leego.rag.rerank.lexical-match-boost`，默认 10。

该改动在补齐标注前的对照中把 hybrid Recall 从 0.889 提到 0.927、nDCG 从 0.763 提到 0.798；补齐标注后最终基线为 0.888 / 0.808。方向被保留，最终数字以本文件基线为准。

## Rerank 实验

已接入 `ProductRerankService`，使用 DashScope `gte-rerank-v2`，对业务重排后的窗口做 cross-encoder 打分。默认 `leego.rag.rerank.enabled=false`。

三种接法在同一份 31 条标注上的结果：

| 方案 | Recall@20 | nDCG@10 | MRR | 误召回@10 | 预算合规 | p50 |
|---|---:|---:|---:|---:|---:|---:|
| hybrid 基线 | **0.888** | 0.808 | 0.892 | 0.106 | **0.957** | 298 ms |
| 全量 rerank 覆盖排序 | 0.833 | 0.742 | 0.862 | 0.083 | 0.929 | 521 ms |
| 业务分 70% + rerank 30% | 0.871 | 0.794 | 0.892 | 0.091 | 0.943 | 542 ms |
| 仅无词法命中查询 + 30% 融合 + min-score 0.15 | 0.888 | **0.811** | **0.906** | **0.073** | 0.933 | 388 ms |

结论：

- 全量 rerank 会明显拉低 category/need 的排序质量，不能直接覆盖业务排序；
- 加权融合仍然低于基线；
- **只在词法没有命中的查询上 rerank** 才有正收益：nDCG +0.003、MRR +0.014、误召回 -0.033，代价是预算合规 -0.024、p50 +90ms；
- `min-score=0.15` 让 `q031 汽车轮胎 米其林` 正确返回 0 条，Zero-result Rate 变为 0.032；
- 收益偏小，默认不开启；如果线上确认模型可用且接受延迟，可开启选择性模式。

选择性模式的配置：

```properties
leego.rag.rerank.enabled=true
leego.rag.rerank.weight=0.3
leego.rag.rerank.top-n=30
leego.rag.rerank.min-score=0.15
leego.rag.rerank.only-without-lexical-match=true
```

模型可用性：`gte-rerank` 返回 403 AccessDenied；`gte-rerank-v2` 可用；`qwen3-reranker-0.6b` 在当前账号下不存在。

## 仍未解决的问题

1. **`q017 防晒霜 敏感肌 60ml`**：基线 Recall 0.200、nDCG 0.383，top 结果大量是面膜/隔离霜。选择性 rerank 把 nDCG 提到 0.493，但召回仍低。需要 query understanding 把“防晒霜”转成类目/属性约束。
2. **`q020 宿舍用的被子 单人`**：Recall 0.514、nDCG 1.000。排序没问题，是 top20 窗口不够；需要更大的候选窗口或分页召回。
3. **`q022 给爸妈买保健品`**：Recall 0.375、nDCG 0.355。自然语言需求词无法转成可靠的商品属性，当前依赖向量相似度，噪声较大。
4. **`q027 书`**：Recall 1.000、nDCG 1.000，但误召回率 0.800。两本书排在前二，nDCG 被正例掩盖；误召回指标才暴露出 8/10 是收纳箱、护手霜等。
5. **预算合规下降**：选择性 rerank 会把部分超预算商品提前，预算合规从 0.957 降到 0.933。如果开启 rerank，建议加预算感知的后置分组排序。
6. **向量阈值挡不住 no-result**：诊断显示 `q030` top1 相似度 0.825、`q031` 0.717，而相关查询 `q027` 只有 0.690。单纯加向量阈值会误伤正常查询。

## 证据检索

| 指标 | 值 |
|---|---:|
| Recall@5 (grade>=1) | 1.000 |
| nDCG@5 | 1.000 |
| MRR | 1.000 |
| Empty-result Rate | 0.000 |
| p50 延迟 | 195 ms |
| p95 延迟 | 256 ms |

上表是 2026-11-24 的旧基线，语料为 9 个 mock 文件，满分只说明检索链路通了，不能说明真实语料上的 RAG 质量。

## 2026-12-19 证据语料更换

- 法规语料改为公开条文节选：《消费者权益保护法》（13 块，含说明块）、《电子商务法》（6 块）、《产品质量法》（5 块）、《广告法》（4 块），按「条」结构化切分，条内超长才用递归切分，`evidenceId` 为 `law-<slug>-<条号>`。
- 商品证据重写为有出处的记录（厂商参数、国家标准、保健食品/医疗器械核验路径），去掉模拟字样，仍保持一商品一块，`evidenceId` 仍为 md5。
- 新增 `sourceFile`、`sourceUrl`、`chunkIndex` 元数据，分析结果里的已采用证据可以追到源文件和块序号。
- 评测集扩到 24 条（17 条法规 + 7 条商品），其中 2 条为库内无答案的负例。**上表指标需在真实语料上重跑后才有效**，不能沿用旧数字。
- 语料指纹变化时会全量重建并清理 `analysis-evidence:` 前缀下不在当前语料内的旧片段；`leego.analysis.evidence-index-version` 已提到 `analysis-evidence-v4-law`，旧语义缓存不再命中。

## 复现命令

```bash
# 构建候选池
mvn -pl leego-web -am test -Dtest=RagEvalPoolBuilderTest \
  -Dtest.excluded.groups= -Dsurefire.failIfNoSpecifiedTests=false

# 商品检索评测
mvn -pl leego-web -am test -Dtest=RagRetrievalEvalTest \
  -Dtest.excluded.groups= -Dsurefire.failIfNoSpecifiedTests=false

# 消融
mvn -pl leego-web -am test -Dtest=RagRetrievalEvalTest \
  -Dtest.excluded.groups= -Dsurefire.failIfNoSpecifiedTests=false \
  -Dleego.rag.retrieval.mode=keyword

# 选择性 rerank
mvn -pl leego-web -am test -Dtest=RagRetrievalEvalTest \
  -Dtest.excluded.groups= -Dsurefire.failIfNoSpecifiedTests=false \
  -Dleego.rag.rerank.enabled=true \
  -Dleego.rag.rerank.weight=0.3 \
  -Dleego.rag.rerank.top-n=30 \
  -Dleego.rag.rerank.min-score=0.15

# 证据检索评测
mvn -pl leego-web -am test -Dtest=EvidenceRetrievalEvalTest \
  -Dtest.excluded.groups= -Dsurefire.failIfNoSpecifiedTests=false
```

报告输出：

- `leego-web/target/rag-eval-report.md`
- `leego-web/target/evidence-eval-report.md`
- 候选池与标注表：`leego-web/target/rag-eval/labeling.csv`

## 下一步

1. 对 q017/q022 做 query understanding：把“防晒霜”“保健品”等意图词映射到类目/属性约束；
2. 对 q020 扩大候选窗口或改进分页召回，而不是继续调 reranker；
3. 如果开启 rerank，增加预算感知的后置分组，修复预算合规下降；
4. 人工复核 `assistant-labels.jsonl` 中 q017/q020/q022/q027 的争议条目；
5. 扩充证据库和困难负例，再讨论证据检索算法。
