package com.leego.analysis.session;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.leego.records.ProductInfo;
import com.leego.service.ProductCandidateSearchService;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.LinkedHashMap;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 单次 VIP 追问专属工具实例。所有修改只进入 turnContext，模型完成前不写数据库。
 */
public class AnalysisSessionAgentTools {

    /** 单次模型尝试允许调用上下文更新 Tool 的最大次数。 */
    private static final int MAX_UPDATE_CALLS = 6;

    /** 本轮待提交业务状态和消息元数据。 */
    private final AnalysisSessionTurnContext turnContext;
    /** 请求是否通过显式动作强制提示进入推荐意图。 */
    private final boolean explicitStartRecommendation;
    /** 从首次分析商品继承的类别。 */
    private final String inheritedCategory;
    /** 推荐上下文补丁合并器。 */
    private final RecommendationContextMerger contextMerger;
    /** 推荐条件充分性判定器。 */
    private final RecommendationReadinessEvaluator readinessEvaluator;
    /** 会话状态转换器。 */
    private final AnalysisSessionStateMachine stateMachine;
    /** 助手响应元数据编解码器。 */
    private final AnalysisSessionResponseMetadataCodec metadataCodec;
    /** Tool 摘要 JSON 序列化器。 */
    private final ObjectMapper objectMapper;
    /** 无副作用的候选商品检索核心。 */
    private final ProductCandidateSearchService candidateSearchService;
    /** 本轮候选白名单，只允许 SubmitProductRecommendation 选择其中的 ID。 */
    private final Map<Long, ProductInfo> candidateWhitelist = new LinkedHashMap<>();

    /** 当前模型尝试已经调用 UpdateRecommendationContext 的次数。 */
    private int updateCallCount;
    /** 当前模型尝试是否已经提交过结构化决策。 */
    private boolean decisionSubmitted;
    /** 当前模型尝试最近一次 Tool 调用的结果。 */
    private RecommendationContextUpdateResult latestResult;
    /** 最近一次候选检索是否完成。 */
    private boolean candidatesSearched;
    /** 最近一次推荐是否已经提交。 */
    private boolean recommendationSubmitted;
    private boolean noCandidates;

    public AnalysisSessionAgentTools(
            AnalysisSessionTurnContext turnContext,
            boolean explicitStartRecommendation,
            String inheritedCategory,
            RecommendationContextMerger contextMerger,
            RecommendationReadinessEvaluator readinessEvaluator,
            AnalysisSessionStateMachine stateMachine,
            AnalysisSessionResponseMetadataCodec metadataCodec,
            ObjectMapper objectMapper,
            ProductCandidateSearchService candidateSearchService
    ) {
        this.turnContext = turnContext;
        this.explicitStartRecommendation = explicitStartRecommendation;
        this.inheritedCategory = inheritedCategory;
        this.contextMerger = contextMerger;
        this.readinessEvaluator = readinessEvaluator;
        this.stateMachine = stateMachine;
        this.metadataCodec = metadataCodec;
        this.objectMapper = objectMapper;
        this.candidateSearchService = candidateSearchService;
    }

    /** 保留纯状态机单元测试及无候选环境的构造方式。 */
    public AnalysisSessionAgentTools(
            AnalysisSessionTurnContext turnContext,
            boolean explicitStartRecommendation,
            String inheritedCategory,
            RecommendationContextMerger contextMerger,
            RecommendationReadinessEvaluator readinessEvaluator,
            AnalysisSessionStateMachine stateMachine,
            AnalysisSessionResponseMetadataCodec metadataCodec,
            ObjectMapper objectMapper
    ) {
        this(turnContext, explicitStartRecommendation, inheritedCategory, contextMerger,
                readinessEvaluator, stateMachine, metadataCodec, objectMapper, null);
    }

    @Tool(
            name = "UpdateRecommendationContext",
            description = "每轮回复前必须调用。提交用户意图和本轮提取的推荐条件补丁；后端会校验条件、轮次和状态，并返回本轮应回答当前商品、澄清意图、提出关键补问或等待商品检索。不要提交推理过程。"
    )
    //这里的 synchronized 不是防多线程，而是防 Reactor 流重试时的并发。
    public synchronized RecommendationContextUpdateResult updateRecommendationContext(
            @ToolParam(description = "本轮结构化意图、推荐条件补丁、是否重置推荐以及建议的关键补问类型")
            RecommendationContextUpdateCommand command
    ) {
        //追问初始化 未完成结构化提交，最近一次tool调用为无
        // Step 1: 重置标记（防止旧的决策被复用）
        decisionSubmitted = false;
        latestResult = null;
        candidatesSearched = false;
        recommendationSubmitted = false;
        noCandidates = false;
        candidateWhitelist.clear();
        // Step 2: 检查调用次数
        if (++updateCallCount > MAX_UPDATE_CALLS) {
            throw new IllegalStateException("UpdateRecommendationContext 调用次数过多");
        }
        // Step 3: 校验必填字段
        if (command == null || command.getIntent() == null) {
            throw new IllegalArgumentException("本轮意图不能为空");
        }
        // Step 4: 获取当前快照（保证一致性）
        AnalysisSessionTurnSnapshot baselineSnapshot = turnContext.snapshot();
        // Step 5: 处理显式推荐意图
        AnalysisSessionIntent intent = explicitStartRecommendation
                ? AnalysisSessionIntent.RECOMMEND_PRODUCTS
                : command.getIntent();
        // Step 6: 根据意图分发处理
        RecommendationContextUpdateResult result = switch (intent) {
            case ANALYSIS_QA -> handleAnalysisAnswer(baselineSnapshot);//解释当前商品
            case UNCERTAIN -> handleUncertainIntent(baselineSnapshot);//意图不明确
            case RECOMMEND_PRODUCTS -> handleRecommendation(command, baselineSnapshot);//商品推荐
        };
        // Step 7: 保存结果并标记已提交
        latestResult = result;
        decisionSubmitted = true;
        return result;
    }

    public synchronized void requireDecisionSubmitted() {
        if (!decisionSubmitted) {
            throw new IllegalStateException("模型未调用 UpdateRecommendationContext 提交结构化决策");
        }
    }

    /** 模型完成本轮前，推荐就绪决策还必须完成候选检索和卡片提交。 */
    public synchronized void requireRecommendationCompleted() {
        // 普通分析问答即使模型遗漏了结构化 Tool，也应保存已经生成的文本。
        // 显式“开始推荐”仍必须提交决策，避免推荐请求绕过候选白名单校验。
        if (!decisionSubmitted) {
            if (explicitStartRecommendation) {
                throw new IllegalStateException("模型未调用 UpdateRecommendationContext 提交结构化决策");
            }
            return;
        }
        if (latestResult != null && latestResult.decision() == AnalysisSessionDecision.SEARCH_PRODUCTS
                && !recommendationSubmitted && !noCandidates) {
            throw new IllegalStateException("模型未完成候选检索和推荐提交");
        }
    }

    public synchronized RecommendationContextUpdateResult latestResult() {
        return latestResult;
    }

    public synchronized AnalysisSessionTurnSnapshot snapshot() {
        return turnContext.snapshot();
    }

    /**
     * 在条件就绪后检索有限候选窗口。检索服务只读，不写搜索历史、queryId 或搜索次数。
     */
    @Tool(
            name = "RagSearchProduct",
            description = "仅在 UpdateRecommendationContext 返回可检索后调用。按已确认推荐条件检索真实商品候选；返回结果中的 productId 才能用于 SubmitProductRecommendation。"
    )
    public synchronized List<ProductInfo> ragSearchProduct(
            @ToolParam(description = "候选窗口大小，范围 1 到 10") int limit
    ) {
        if (!decisionSubmitted || latestResult == null
                || latestResult.decision() != AnalysisSessionDecision.SEARCH_PRODUCTS
                || !latestResult.readiness().ready()) {
            throw new IllegalStateException("推荐条件尚未达到可检索状态");
        }
        if (candidateSearchService == null) {
            throw new IllegalStateException("候选商品检索服务未配置");
        }
        int safeLimit = Math.max(1, Math.min(limit <= 0 ? 8 : limit, 10));
        RecommendationContext context = latestResult.recommendationContext();
        if (context == null) {
            throw new IllegalStateException("推荐上下文不存在");
        }
        String query = buildCandidateQuery(context);
        if (query.isBlank()) {
            throw new IllegalStateException("推荐条件缺少可执行查询文本");
        }
        Double budget = null;
        if (context.getBudget() != null) {
            if (context.getBudget().getMax() != null) {
                budget = context.getBudget().getMax().doubleValue();
            } else if (context.getBudget().getMin() != null) {
                budget = context.getBudget().getMin().doubleValue();
            }
        }
        List<ProductInfo> candidates = candidateSearchService.findCandidates(
                candidateSearchService.normalizeQuery(query), budget, safeLimit,
                "vip-" + UUID.randomUUID().toString().substring(0, 8));
        candidateWhitelist.clear();
        recommendationSubmitted = false;
        Set<Long> excludedIds = context.getExcludeProductIds() == null
                ? Set.of() : new HashSet<>(context.getExcludeProductIds());
        for (ProductInfo candidate : candidates) {
            if (candidate != null && candidate.productId() != null) {
                if (!excludedIds.contains(candidate.productId())) {
                    candidateWhitelist.put(candidate.productId(), candidate);
                }
            }
        }
        candidatesSearched = true;
        noCandidates = candidateWhitelist.isEmpty();
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("tool", "RagSearchProduct");
        summary.put("candidateProductIds", List.copyOf(candidateWhitelist.keySet()));
        summary.put("candidateCount", candidateWhitelist.size());
        summary.put("query", query);
        if (budget != null) {
            summary.put("budget", budget);
        }
        summary.put("retrievalVersion", "ProductCandidateSearchService");
        turnContext.stageAssistantMetadata("TEXT", turnContext.snapshot().payloadJson(),
                null, writeJson(summary));
        return List.copyOf(candidateWhitelist.values());
    }

    /** 无参重载便于服务端单元测试和固定窗口调用。 */
    public synchronized List<ProductInfo> ragSearchProduct() {
        return ragSearchProduct(8);
    }

    /**
     * 只接受本轮候选白名单中的商品 ID，商品事实从白名单重新组装，模型不能改价格和名称。
     */
    @Tool(
            name = "SubmitProductRecommendation",
            description = "提交最多三个经过候选检索的商品。productId 必须来自本轮 RagSearchProduct 返回结果且不能重复；商品名称、图片、标签和报价由后端事实重新组装。"
    )
    public synchronized List<ProductRecommendationCard> submitProductRecommendation(
            @ToolParam(description = "最多三个候选商品及模型生成的解释字段") List<ProductRecommendationSubmission> submissions
    ) {
        if (!candidatesSearched) {
            throw new IllegalStateException("必须先调用 RagSearchProduct");
        }
        if ((submissions == null || submissions.isEmpty()) && noCandidates) {
            recommendationSubmitted = true;
            turnContext.stageAssistantMetadata("TEXT", turnContext.snapshot().payloadJson(), null,
                    writeJson(Map.of("tool", "SubmitProductRecommendation", "candidateCount", 0)));
            return List.of();
        }
        if (submissions == null || submissions.isEmpty() || submissions.size() > 3) {
            throw new IllegalArgumentException("推荐商品数量必须在 1 到 3 之间");
        }
        Set<Long> seen = new HashSet<>();
        List<ProductRecommendationCard> cards = new ArrayList<>();
        for (ProductRecommendationSubmission submission : submissions) {
            if (submission == null || submission.getProductId() == null
                    || !seen.add(submission.getProductId())) {
                throw new IllegalArgumentException("推荐商品 ID 不能为空且不能重复");
            }
            ProductInfo fact = candidateWhitelist.get(submission.getProductId());
            if (fact == null) {
                throw new IllegalArgumentException("推荐商品 ID 不在本轮候选白名单中: " + submission.getProductId());
            }
            cards.add(new ProductRecommendationCard(
                    fact.productId(), fact.name(), fact.img(), fact.tag(), fact.matchReasons(),
                    fact.platforms(), cleanExplanation(submission.getReason()),
                    cleanList(submission.getMatchedConditions()), cleanList(submission.getMissingInformation())));
        }
        RecommendationContext context = latestResult.recommendationContext();
        List<String> missing = new ArrayList<>(context.getMissingFields() == null
                ? List.of() : context.getMissingFields());
        ProductRecommendationPayload payload = new ProductRecommendationPayload(
                AnalysisSessionResponseKind.RECOMMENDATION_PRESENTED.name(),
                RecommendationContext.CURRENT_SCHEMA_VERSION, context,
                context.getAssumptions(), missing, cards);
        turnContext.stageAssistantMetadata(
                "PRODUCT_RECOMMENDATION", writeJson(payload), null,
                writeJson(Map.of("tool", "SubmitProductRecommendation",
                        "candidateProductIds", List.copyOf(candidateWhitelist.keySet()),
                        "submittedProductIds", cards.stream().map(ProductRecommendationCard::productId).toList(),
                        "candidateCount", candidateWhitelist.size())));
        AnalysisSessionState targetState = stateMachine.transition(
                turnContext.snapshot().targetState(), AnalysisSessionDecision.PRESENT_RECOMMENDATIONS,
                latestResult.readiness(), cards.size());
        turnContext.stageSessionUpdate(targetState, context, latestResult.readiness().effectiveRoundCount());
        recommendationSubmitted = true;
        return List.copyOf(cards);
    }

    private String buildCandidateQuery(RecommendationContext context) {
        List<String> parts = new ArrayList<>();
        if (context.getQueryText() != null) parts.add(context.getQueryText());
        if (context.getCategory() != null) parts.add(context.getCategory().getValue());
        if (context.getUseCases() != null) parts.addAll(context.getUseCases());
        if (context.getMustHave() != null) parts.addAll(context.getMustHave());
        if (context.getPreferences() != null) parts.addAll(context.getPreferences());
        if (context.getExclude() != null && !context.getExclude().isEmpty()) {
            parts.add("不含 " + String.join(" ", context.getExclude()));
        }
        return parts.stream().filter(value -> value != null && !value.isBlank())
                .map(String::trim).distinct().reduce((left, right) -> left + " " + right).orElse("");
    }

    private String cleanExplanation(String value) {
        if (value == null || value.isBlank()) return "基于当前推荐条件匹配";
        return value.trim().length() > 300 ? value.trim().substring(0, 300) : value.trim();
    }

    private List<String> cleanList(List<String> values) {
        if (values == null) return List.of();
        return values.stream().filter(value -> value != null && !value.isBlank())
                .map(String::trim).distinct().limit(20).toList();
    }

    /**
     *意图1：解释商品
     * @param baseline
     * @return
     */
    private RecommendationContextUpdateResult handleAnalysisAnswer(
            AnalysisSessionTurnSnapshot baseline
    ) {
        // ① 计算目标轮次
        int targetRoundCount = baseline.expectedState() == AnalysisSessionState.RECOMMENDATION_COLLECTING
                ? turnContext.effectiveRoundCount() // 如果在收集中，保持轮次
                : baseline.expectedRoundCount();// 否则保持原轮次
        // ② 状态机转换
        AnalysisSessionState targetState = stateMachine.transition(
                baseline.expectedState(),
                AnalysisSessionDecision.ANSWER_ANALYSIS, // 决策：回答分析问题
                readinessEvaluator.evaluate(baseline.expectedRecommendationContext(), targetRoundCount),
                0
        );
        // ③ 暂存会话更新（不写数据库）
        turnContext.stageSessionUpdate(
                targetState, baseline.expectedRecommendationContext(), targetRoundCount);
        // ④ 暂存响应元数据
        stageResponseMetadata(
                AnalysisSessionResponseKind.ANALYSIS_ANSWER,
                null,
                AnalysisSessionDecision.ANSWER_ANALYSIS,
                targetState,
                null
        );
        // ⑤ 返回结果给模型
        return new RecommendationContextUpdateResult(
                AnalysisSessionDecision.ANSWER_ANALYSIS,
                targetState,
                baseline.expectedRecommendationContext(),
                readinessEvaluator.evaluate(baseline.expectedRecommendationContext(), targetRoundCount),
                null,
                "直接回答用户关于当前商品或首次分析的问题，不要转入商品推荐。"
        );
    }

    /**
     * 意图不明确
     * @param baseline
     * @return
     */
    private RecommendationContextUpdateResult handleUncertainIntent(
            AnalysisSessionTurnSnapshot baseline
    ) {
        AnalysisSessionState targetState = stateMachine.transition(
                baseline.expectedState(),
                AnalysisSessionDecision.CLARIFY_INTENT,
                readinessEvaluator.evaluate(
                        baseline.expectedRecommendationContext(), baseline.expectedRoundCount()),
                0
        );
        turnContext.stageSessionUpdate(
                baseline.expectedState(),
                baseline.expectedRecommendationContext(),
                baseline.expectedRoundCount()
        );
        stageResponseMetadata(
                AnalysisSessionResponseKind.INTENT_CLARIFICATION,
                null,
                AnalysisSessionDecision.CLARIFY_INTENT,
                targetState,
                null
        );
        return new RecommendationContextUpdateResult(
                AnalysisSessionDecision.CLARIFY_INTENT,
                targetState,
                baseline.expectedRecommendationContext(),
                readinessEvaluator.evaluate(
                        baseline.expectedRecommendationContext(), baseline.expectedRoundCount()),
                null,
                "只询问用户是要继续解释当前商品，还是开始寻找其他商品；不要修改推荐条件。"
        );
    }

    /**
     * 商品推荐
     * @param command
     * @param baseline
     * @return
     */
    private RecommendationContextUpdateResult handleRecommendation(
            RecommendationContextUpdateCommand command,
            AnalysisSessionTurnSnapshot baseline
    ) {
        // ① 检查是否要重置推荐
        boolean reset = Boolean.TRUE.equals(command.getResetRecommendation());
        RecommendationContext baseContext = reset
                ? RecommendationContext.empty()// 清空重来
                : baseline.expectedRecommendationContext(); // 继续累积
        int targetRoundCount = reset ? 0 : turnContext.effectiveRoundCount();
        // ② 继承首次分析的商品类别（如果用户没指定）
        baseContext = inheritCategory(baseContext);
        // ③ 合并补丁
        RecommendationContext merged = contextMerger.merge(baseContext, command.getPatch());
        // ④ 判断条件是否充分
        RecommendationReadiness readiness = readinessEvaluator.evaluate(merged, targetRoundCount);
        // ⑤ 根据就绪状态决定下一步
        AnalysisSessionDecision decision;
        AnalysisSessionState targetState;
        RecommendationQuestionKey questionKey = null;
        AnalysisSessionResponseKind responseKind;
        String instruction;

        // 首轮进入推荐流程时，即便模型已把条件填满，也强制先追问确认一轮，
        // 避免“随便就推荐、不追问”的体验。
        boolean firstRound = targetRoundCount == 0;
        if (readiness.ready() && !firstRound) {     // 条件充分且非首轮，准备检索
            decision = AnalysisSessionDecision.SEARCH_PRODUCTS;
            targetState = stateMachine.transition(
                    baseline.expectedState(), decision, readiness, 0);
            responseKind = AnalysisSessionResponseKind.RECOMMENDATION_READY;
            instruction = "推荐条件已经达到可检索状态。必须先调用 RagSearchProduct 获取真实候选，再调用 SubmitProductRecommendation 提交最多三个候选；在工具完成前不要编造商品、价格或排名。";
        } else {// 条件不足或首轮强制确认，需要补问
            if (targetRoundCount >= RecommendationReadinessEvaluator.MAX_CLARIFICATION_ROUNDS) {
                throw new IllegalStateException("第三轮后必须提供可执行 queryText 和目标类别");
            }
            questionKey = firstRound && readiness.ready()
                    ? RecommendationQuestionKey.QUERY_GOAL
                    : resolveQuestionKey(command.getQuestionKey(), readiness.missingFields());
            decision = AnalysisSessionDecision.ASK_CLARIFICATION;
            targetState = stateMachine.transition(
                    baseline.expectedState(), decision, readiness, 0);
            responseKind = AnalysisSessionResponseKind.RECOMMENDATION_CLARIFICATION;
            instruction = clarificationInstruction(questionKey);
        }
        // ⑥ 暂存会话更新
        turnContext.stageSessionUpdate(targetState, merged, targetRoundCount);
        // ⑦ 暂存响应元数据
        stageResponseMetadata(responseKind, questionKey, decision, targetState, readiness);
        // ⑧ 返回结果
        return new RecommendationContextUpdateResult(
                decision,
                targetState,
                merged,
                readiness,
                questionKey,
                instruction
        );
    }

    //（类别继承）
    private RecommendationContext inheritCategory(RecommendationContext context) {
        // 如果用户已经指定类别，或者没有可继承的类别，直接返回
        if (context.getCategory() != null || inheritedCategory == null || inheritedCategory.isBlank()) {
            return context;
        }

        // 创建继承补丁
        RecommendationContextPatch inherited = RecommendationContextPatch.builder()
                .category(RecommendationContext.SourcedText.builder()
                        .value(inheritedCategory)
                        .source(RecommendationSource.INHERITED_ANALYSIS)  // ← 来源标记
                        .build())
                .build();

        // 合并
        return contextMerger.merge(context, inherited);
    }

//决定补问类型
    private RecommendationQuestionKey resolveQuestionKey(
            RecommendationQuestionKey requested,
            List<String> missingFields
    ) {
        RecommendationQuestionKey resolved = requested == null
                ? defaultQuestionKey(missingFields)
                : requested;
        boolean valid = switch (resolved) {
            case QUERY_GOAL -> missingFields.contains("queryText");
            case CATEGORY -> missingFields.contains("category");
            case USE_CASE, MUST_HAVE, PREFERENCE -> missingFields.contains("selectionSignal");
        };
        if (!valid) {
            throw new IllegalArgumentException("关键补问类型与当前缺失条件不匹配");
        }
        return resolved;
    }

    private RecommendationQuestionKey defaultQuestionKey(List<String> missingFields) {
        if (missingFields.contains("queryText")) {
            return RecommendationQuestionKey.QUERY_GOAL;
        }
        if (missingFields.contains("category")) {
            return RecommendationQuestionKey.CATEGORY;
        }
        return RecommendationQuestionKey.USE_CASE;
    }

//生成补问指令给ai
    private String clarificationInstruction(RecommendationQuestionKey questionKey) {
        String focus = switch (questionKey) {
            case QUERY_GOAL -> "用户具体想找什么样的商品或解决什么问题";
            case CATEGORY -> "用户希望推荐的商品类别";
            case USE_CASE -> "最主要的使用场景";
            case MUST_HAVE -> "绝对不能缺少的功能或硬条件";
            case PREFERENCE -> "最优先考虑的选择偏好";
        };
        return "只提出一个问题，优先确认“" + focus
                + "”；同时用一句短话邀请用户顺带补充预算、用途、偏好或其他限制。";
    }

    //暂存响应元数据
    private void stageResponseMetadata(
            AnalysisSessionResponseKind responseKind,
            RecommendationQuestionKey questionKey,
            AnalysisSessionDecision decision,
            AnalysisSessionState targetState,
            RecommendationReadiness readiness
    ) {
        // ① 创建响应元数据（用于下一轮判断）
        AnalysisSessionResponseMetadata metadata = new AnalysisSessionResponseMetadata(
                responseKind,
                questionKey,
                RecommendationContext.CURRENT_SCHEMA_VERSION
        );

        // ② 创建工具摘要（用于审计和调试）
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("tool", "UpdateRecommendationContext");
        summary.put("decision", decision.name());
        summary.put("targetState", targetState.name());
        if (readiness != null) {
            summary.put("ready", readiness.ready());
            summary.put("forcedByRoundLimit", readiness.forcedByRoundLimit());
            summary.put("effectiveRoundCount", readiness.effectiveRoundCount());
            summary.put("missingFields", readiness.missingFields());
        }

        // ③ 暂存到 turnContext
        turnContext.stageAssistantMetadata(
                "TEXT",
                metadataCodec.write(metadata),  // 序列化元数据
                null,
                writeJson(summary)              // 序列化摘要
        );
    }


    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("追问工具摘要无法序列化", ex);
        }
    }
}
