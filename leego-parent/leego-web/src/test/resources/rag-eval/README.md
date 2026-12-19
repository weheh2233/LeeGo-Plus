# RAG 检索评测集

这套评测集用于回答两个问题：

1. 商品搜索的候选召回和排序有没有变好？
2. 商品分析/追问使用的证据检索能不能命中正确证据？

评测不追求“跑一次觉得更准”，而是固定查询集、固定候选池、固定索引版本，比较不同召回模式或不同代码版本。

## 目录

```text
rag-eval/
├── queries.jsonl            商品检索查询集
├── qrels.jsonl              冻结的相关性标注（productId 或 productCode）
├── assistant-labels.jsonl   助手标注（每条查询 top14 候选），与人工 qrels 分开
├── evidence-queries.jsonl   证据检索问题集
├── evidence-qrels.jsonl     证据相关性标注（evidenceId）
└── README.md
```

候选池构建和人工标注表会输出到 `target/rag-eval/`，不提交到仓库。

## 一、商品检索评测

### 1. 前置条件

- MySQL、Redis、Elasticsearch 已启动；
- 商品已导入，向量索引和 ES 关键词索引已构建；
- `DASHSCOPE_API_KEY` 可用（向量召回需要 embedding）。

### 2. 构建候选池

```bash
mvn -pl leego-web -am test \
  -Dtest=RagEvalPoolBuilderTest \
  -Dtest.excluded.groups= \
  -Dsurefire.failIfNoSpecifiedTests=false
```

输出：

- `target/rag-eval/labeling.csv`：人工标注表；
- `target/rag-eval/pool.jsonl`：每个候选的来源和排名，便于分析漏召回；
- `target/rag-eval/queries.jsonl`：查询集副本。

候选池由四路合并：

```text
ES BM25 top50
∪ 向量 top50
∪ MySQL FULLTEXT top50
∪ 全库随机 20 条
```

只标注生产系统 top20 会让 Recall@K 失去意义，因此候选池必须比生产召回更宽。

### 3. 标注

在 `target/rag-eval/labeling.csv` 的 `grade` 列填写：

| grade | 含义 |
|---|---|
| 3 | 精确匹配：同品牌同型号/同款，或查询明确指向的唯一商品 |
| 2 | 强替代：同品类同定位，满足主要硬条件，用户大概率可接受 |
| 1 | 弱相关：同大类，但关键属性、人群或预算明显不符 |
| 0 | 不相关 |

`note` 列可选，用于记录判断理由。没有把握的行可以先留空，评测会跳过未标注项。

预算不直接决定 grade，但会在评测报告里单独计算“预算合规率@10”。

保存时请使用 UTF-8 编码，避免 Excel 默认 GBK 导致中文乱码。

### 4. 运行评测

```bash
mvn -pl leego-web -am test \
  -Dtest=RagRetrievalEvalTest \
  -Dtest.excluded.groups= \
  -Dsurefire.failIfNoSpecifiedTests=false
```

报告输出到 `target/rag-eval-report.md`，包含：

- Recall@20（grade≥2）
- nDCG@10
- MRR
- Precision@10
- 预算合规率@10
- Zero-result Rate
- p50 / p95 延迟
- 按查询类型分组结果
- 逐查询的 Top5 productId

### 5. 做消融对比

```bash
# 仅关键词
mvn -pl leego-web -am test -Dtest=RagRetrievalEvalTest \
  -Dtest.excluded.groups= -Dsurefire.failIfNoSpecifiedTests=false \
  -Dleego.rag.retrieval.mode=keyword

# 仅向量
mvn -pl leego-web -am test -Dtest=RagRetrievalEvalTest \
  -Dtest.excluded.groups= -Dsurefire.failIfNoSpecifiedTests=false \
  -Dleego.rag.retrieval.mode=vector

# 混合（默认）
mvn -pl leego-web -am test -Dtest=RagRetrievalEvalTest \
  -Dtest.excluded.groups= -Dsurefire.failIfNoSpecifiedTests=false \
  -Dleego.rag.retrieval.mode=hybrid
```

每次对比要保持 `indexVersion` 和商品快照一致，否则数字不可比。

### 6. 查询集划分

`queries.jsonl` 的 `split` 字段：

- `dev`：调阈值、调权重；
- `test`：冻结，只在版本对比时使用。

只跑某一划分：

```bash
-Dleego.eval.split=test
```

### 7. qrels 格式

`qrels.jsonl` 支持两种定位方式：

```json
{"qid":"q001","productId":123,"grade":3}
{"qid":"q002","productCode":"openbg-xxx","grade":2}
```

`productCode` 用于跨数据库导入保持稳定；`productId` 更适合人工标注结果。
候选池导出的 `labeling.csv` 优先级高于 `qrels.jsonl`，便于在冻结集上迭代。

样例中的 6 条精确匹配 qrels 依赖 `test-data/openbg-align-10k` 已导入；如果没导入，评测会自动跳过无法解析的条目，并继续输出延迟、零结果率等指标。

## 二、证据检索评测

```bash
mvn -pl leego-web -am test \
  -Dtest=EvidenceRetrievalEvalTest \
  -Dtest.excluded.groups= \
  -Dsurefire.failIfNoSpecifiedTests=false
```

报告输出到 `target/evidence-eval-report.md`，包含 Recall@5、nDCG@5、MRR、空结果率和逐查询 Top evidenceId。

证据相关度：

| grade | 含义 |
|---|---|
| 2 | 直接支持问题或结论 |
| 1 | 背景或部分相关 |
| 0 | 无关 |

当前 `analysis-evidence/` 只有 9 个 mock 文件，样例 qrels 的 evidenceId 由
`EvidenceIndexInitializer` 的分块规则计算得出。如果修改了证据文件内容，需要重新计算 evidenceId。

## 三、指标口径

- **Recall@K**：池内 grade≥2 的商品中，有多少进入 topK。池化召回要注明是 pooled Recall；
- **nDCG@K**：分级相关性排序质量，gain=`2^grade-1`，discount=`1/log2(i+1)`；
- **MRR**：第一个相关结果的平均倒数排名；
- **Precision@K**：topK 中相关结果占比，分母固定为 K；
- **已标注误召回率@K**：topK 中已标注候选里 grade=0 的比例；未标注候选不计入分母；
- **预算合规率@K**：topK 中有报价的商品里，最低价不超过预算的比例；
- **Zero-result Rate**：返回为空的比例。

没有 qrels 的查询不算 0 分，而是从对应指标中排除。

`assistant-labels.jsonl` 是助手按同一套规则标注的候选，当前只覆盖每条查询的 top14，
因此 Recall 是部分池口径。与人工/规则 `qrels.jsonl` 冲突时以 `qrels.jsonl` 为准。

## 四、维护约定

1. `test` 集冻结，阈值和权重只在 `dev` 上调；
2. 商品目录大幅变更后，重新校验 grade≥2 的标注；
3. 每次改动检索算法后，递增 `RETRIEVAL_VERSION`，避免候选缓存串用；
4. 报告里同时记录 `indexVersion`、检索模式和时间；
5. 100–200 条查询时，2–3 个点的 nDCG 差异可能是噪声，建议做 bootstrap 置信区间或 paired permutation test。

## 五、已知边界

- 当前候选池的随机采样是全库随机，不是同品类随机，适合抓明显误召回，但对同品类漏召回不敏感；
- 评测直接调用服务层，不经过 HTTP/JWT，因此不覆盖接口层问题；
- 商品检索评测关闭候选缓存，测的是真实召回与重排，不是缓存命中率；
- 证据库已更换为公开法规条文节选（消保法、电子商务法、产品质量法）加 7 份商品证据；法规按条切分，`evidenceId` 为语义 ID，评测集的 qrels 可直接对照条号复核。
