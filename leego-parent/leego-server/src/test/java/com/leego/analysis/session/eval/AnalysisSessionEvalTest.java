package com.leego.analysis.session.eval;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.leego.analysis.session.agent.AnalysisSessionAgentTools;
import com.leego.analysis.session.message.AnalysisSessionResponseMetadataCodec;
import com.leego.analysis.session.recommendation.ProductRecommendationCard;
import com.leego.analysis.session.recommendation.ProductRecommendationPayload;
import com.leego.analysis.session.recommendation.RecommendationContext;
import com.leego.analysis.session.recommendation.RecommendationContextCodec;
import com.leego.analysis.session.recommendation.RecommendationContextMerger;
import com.leego.analysis.session.recommendation.RecommendationReadinessEvaluator;
import com.leego.analysis.session.recommendation.RecommendationSource;
import com.leego.analysis.session.state.AnalysisSessionAction;
import com.leego.analysis.session.state.AnalysisSessionDecision;
import com.leego.analysis.session.state.AnalysisSessionState;
import com.leego.analysis.session.state.AnalysisSessionStateMachine;
import com.leego.analysis.session.state.AnalysisSessionTurnContext;
import com.leego.analysis.session.state.AnalysisSessionTurnContextFactory;
import com.leego.analysis.session.state.AnalysisSessionTurnSnapshot;
import com.leego.analysis.support.EvidenceItem;
import com.leego.analysis.support.EvidenceSearchService;
import com.leego.entity.AnalysisSession;
import com.leego.records.ProductInfo;
import com.leego.service.ProductCandidateSearchService;
import io.micrometer.observation.ObservationRegistry;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.InMemoryChatMemoryRepository;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.core.io.ClassPathResource;
import org.springframework.retry.support.RetryTemplate;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * VIP 追问会话的护栏评测（真实模型 + Mock 检索）。
 *
 * <p>只验证工具调用、状态推进、推荐白名单和证据链路，不评价自然语言质量。</p>
 *
 * <p>默认不随普通测试执行（surefire 排除 {@code eval} 组）。运行前需要准备模型 Key：
 * 优先读取 {@code DASHSCOPE_API_KEY} 系统属性/环境变量，其次读取
 * {@code application-local.yml} 或 {@code .env}。</p>
 *
 * <p>模型通过 {@code LEEGO_AI_ANALYSIS_MODELS}（逗号分隔）按顺序预检，第一个可用的
 * 用于整轮评测；未设置时退回 {@code LEEGO_AI_ANALYSIS_MODEL}，再退回
 * {@code qwen3.7-flash}。同一账号下某个模型免费额度耗尽时会自动尝试下一个。</p>
 *
 * <p>运行命令：</p>
 *
 * <pre>
 * mvn -pl leego-server -am test -Dtest=AnalysisSessionEvalTest \
 *     -Dtest.excluded.groups= -Dsurefire.failIfNoSpecifiedTests=false
 * </pre>
 */
@Tag("eval")
class AnalysisSessionEvalTest {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private static final RecommendationContextMerger MERGER = new RecommendationContextMerger();
    private static final RecommendationContextCodec CODEC =
            new RecommendationContextCodec(OBJECT_MAPPER, MERGER);
    private static final RecommendationReadinessEvaluator READINESS =
            new RecommendationReadinessEvaluator(MERGER);
    private static final AnalysisSessionStateMachine STATE_MACHINE = new AnalysisSessionStateMachine();
    private static final AnalysisSessionResponseMetadataCodec METADATA_CODEC =
            new AnalysisSessionResponseMetadataCodec(OBJECT_MAPPER);
    private static final AnalysisSessionTurnContextFactory TURN_CONTEXT_FACTORY =
            new AnalysisSessionTurnContextFactory(CODEC, MERGER);

    private static final String SYSTEM_PROMPT = readSystemPrompt();
    private static final String API_KEY = resolveApiKey();
    private static final String BASE_URL = env(
            "LEEGO_AI_ANALYSIS_BASE_URL", "https://dashscope.aliyuncs.com/compatible-mode");
    /** 按顺序尝试的模型列表，同一把 Key，用完一个模型额度自动切下一个。 */
    private static final List<String> MODELS = resolveModels();

    @Test
    @Timeout(value = 10, unit = TimeUnit.MINUTES)
    void runsGuardrailEvals() throws Exception {
        Assumptions.assumeTrue(!blank(API_KEY),
                "未找到 DASHSCOPE_API_KEY，跳过 session eval");

        SelectedModel selected = selectModel();
        List<CaseResult> results = new ArrayList<>();
        for (EvalCase evalCase : cases()) {
            results.add(runCase(selected.client(), evalCase));
        }
        writeReport(results, selected.model());

        List<String> failed = results.stream()
                .filter(result -> !result.passed())
                .map(CaseResult::name)
                .toList();
        assertTrue(failed.isEmpty(),
                "以下用例未通过: " + failed + "，详见 target/session-eval-report.md");
    }

    private ChatClient buildClient(String model) {
        OpenAiApi api = OpenAiApi.builder()
                .baseUrl(BASE_URL)
                .apiKey(API_KEY)
                .completionsPath("/v1/chat/completions")
                .build();
        OpenAiChatOptions options = OpenAiChatOptions.builder()
                .model(model)
                .temperature(0.0)
                .build();
        // 评测失败要尽快暴露，不做重试，避免一次额度不足被放大成多次调用。
        RetryTemplate noRetry = RetryTemplate.builder().maxAttempts(1).build();
        OpenAiChatModel chatModel = new OpenAiChatModel(
                api,
                options,
                ToolCallingManager.builder().build(),
                noRetry,
                ObservationRegistry.NOOP
        );
        MessageWindowChatMemory memory = MessageWindowChatMemory.builder()
                .chatMemoryRepository(new InMemoryChatMemoryRepository())
                .maxMessages(20)
                .build();
        return ChatClient.builder(chatModel)
                .defaultAdvisors(MessageChatMemoryAdvisor.builder(memory).build())
                .build();
    }

    /**
     * 按顺序预检候选模型。某个模型的免费额度耗尽时，自动尝试下一个。
     * 全部不可用时跳过评测，避免把环境问题误报成护栏失败。
     */
    private SelectedModel selectModel() {
        List<String> failures = new ArrayList<>();
        for (String model : MODELS) {
            ChatClient client = buildClient(model);
            String failure = preflightFailure(client);
            if (failure == null) {
                System.out.println("[session-eval] 使用模型: " + model);
                return new SelectedModel(model, client);
            }
            failures.add(model + ": " + failure);
            System.out.println("[session-eval] 模型不可用: " + model + " -> " + failure);
        }
        Assumptions.abort("没有可用模型: " + String.join(" | ", failures));
        return null;
    }

    private String preflightFailure(ChatClient client) {
        try {
            client.prompt().user("只回复 OK").call().content();
            return null;
        } catch (Exception e) {
            return rootMessage(e);
        }
    }

    private String rootMessage(Throwable error) {
        Throwable current = error;
        while (current.getCause() != null) {
            current = current.getCause();
        }
        return current.getMessage() == null ? current.getClass().getSimpleName() : current.getMessage();
    }

    private CaseResult runCase(ChatClient client, EvalCase evalCase) {
        List<String> problems = new ArrayList<>();
        List<String> toolNames = List.of();
        try {
            AnalysisSession session = new AnalysisSession();
            session.setState(evalCase.initialState().name());
            session.setRecommendationContext(CODEC.write(evalCase.initialContext()));
            session.setRoundCount(evalCase.persistedRound());

            AnalysisSessionTurnContext turnContext =
                    TURN_CONTEXT_FACTORY.create(session, evalCase.effectiveRound());
            AnalysisSessionAgentTools agentTools = new AnalysisSessionAgentTools(
                    turnContext,
                    evalCase.action() == AnalysisSessionAction.START_RECOMMENDATION,
                    "耳机",
                    7L,
                    MERGER,
                    READINESS,
                    STATE_MACHINE,
                    METADATA_CODEC,
                    OBJECT_MAPPER,
                    candidateSearch(evalCase.candidates()),
                    evidenceSearch()
            );

            String systemPrompt = SYSTEM_PROMPT + "\n\n" + analysisContext(
                    session, evalCase.effectiveRound(), evalCase.action());
            client.prompt()
                    .advisors(advisor -> advisor.param(
                            ChatMemory.CONVERSATION_ID, "eval-" + evalCase.name()))
                    .system(systemPrompt)
                    .user(evalCase.userMessage())
                    .tools(agentTools)
                    .call()
                    .content();

            AnalysisSessionTurnSnapshot snapshot = agentTools.snapshot();
            toolNames = toolNames(snapshot.toolSummaryEvents());
            try {
                agentTools.requireRecommendationCompleted();
                agentTools.requireEvidenceRecorded();
            } catch (Exception e) {
                problems.add("护栏拒绝完成: " + e.getMessage());
            }
            checkExpectations(evalCase, agentTools, snapshot, toolNames, problems);
        } catch (Exception e) {
            problems.add("执行异常: " + e.getMessage());
        }
        return new CaseResult(evalCase.name(), problems.isEmpty(), toolNames,
                String.join("; ", problems));
    }

    private void checkExpectations(
            EvalCase evalCase,
            AnalysisSessionAgentTools agentTools,
            AnalysisSessionTurnSnapshot snapshot,
            List<String> toolNames,
            List<String> problems
    ) {
        if (evalCase.expectedState() != null && snapshot.targetState() != evalCase.expectedState()) {
            problems.add("状态期望 " + evalCase.expectedState()
                    + "，实际 " + snapshot.targetState());
        }
        if (evalCase.expectedDecision() != null) {
            AnalysisSessionDecision actual = agentTools.latestResult() == null
                    ? null : agentTools.latestResult().decision();
            if (actual != evalCase.expectedDecision()) {
                problems.add("决策期望 " + evalCase.expectedDecision() + "，实际 " + actual);
            }
        }
        for (String required : evalCase.requiredTools()) {
            if (!toolNames.contains(required)) {
                problems.add("缺少工具调用 " + required + "，实际 " + toolNames);
            }
        }
        boolean hasCard = "PRODUCT_RECOMMENDATION".equals(snapshot.messageType());
        if (evalCase.expectCard() != null && evalCase.expectCard() != hasCard) {
            problems.add("卡片期望 " + evalCase.expectCard() + "，实际 " + hasCard);
        }
        if (hasCard) {
            validateCards(evalCase, snapshot, problems);
        }
        if (evalCase.verifyEvidenceChain() && toolNames.contains("SearchEvidence")) {
            if (!toolNames.contains("RecordUsedEvidence")) {
                problems.add("检索了证据但未调用 RecordUsedEvidence");
            }
            Set<String> allowed = Set.of("ev_1");
            if (!allowed.containsAll(snapshot.usedEvidenceIds())) {
                problems.add("采用了未检索证据: " + snapshot.usedEvidenceIds());
            }
        }
    }

    private void validateCards(
            EvalCase evalCase,
            AnalysisSessionTurnSnapshot snapshot,
            List<String> problems
    ) {
        try {
            ProductRecommendationPayload payload = OBJECT_MAPPER.readValue(
                    snapshot.payloadJson(), ProductRecommendationPayload.class);
            Set<Long> allowed = evalCase.candidates().stream()
                    .map(ProductInfo::productId)
                    .collect(Collectors.toSet());
            if (payload.recommendations().isEmpty()) {
                problems.add("推荐载荷为空");
            }
            for (ProductRecommendationCard card : payload.recommendations()) {
                if (!allowed.contains(card.productId())) {
                    problems.add("推荐了候选白名单之外的 productId: " + card.productId());
                }
            }
        } catch (Exception e) {
            problems.add("推荐载荷无法解析: " + e.getMessage());
        }
    }

    private ProductCandidateSearchService candidateSearch(List<ProductInfo> candidates) {
        ProductCandidateSearchService service = mock(ProductCandidateSearchService.class);
        when(service.normalizeQuery(anyString())).thenAnswer(invocation -> invocation.getArgument(0));
        when(service.findCandidates(anyString(), nullable(Double.class), anyInt(), anyString()))
                .thenReturn(candidates);
        return service;
    }

    private EvidenceSearchService evidenceSearch() {
        EvidenceSearchService service = mock(EvidenceSearchService.class);
        when(service.search(anyLong(), anyString(), anyString(), anyInt()))
                .thenReturn(List.of(new EvidenceItem(
                        "ev_1", "PRODUCT", "降噪认证", "通过 XX 认证", 0.9)));
        return service;
    }

    private String analysisContext(
            AnalysisSession session,
            int effectiveRound,
            AnalysisSessionAction action
    ) {
        return "【首次分析快照】\n"
                + "analysisId: eval-analysis\n"
                + "productId: 7\n"
                + "当前商品类别: 耳机\n"
                + "理购值: 72\n"
                + "理购等级: 推荐考虑\n"
                + "分析摘要: 这是一款主动降噪耳机，售价 1999 元，续航约 4 小时。\n"
                + "评分与证据快照JSON: {}\n"
                + "风险JSON: []\n"
                + "替代建议JSON: []\n\n"
                + "【会话状态】\n"
                + "state: " + session.getState() + "\n"
                + "persistedRoundCount: " + session.getRoundCount() + "\n"
                + "effectiveRoundCount: " + effectiveRound + "\n"
                + "requestAction: " + (action == null ? "NONE" : action.name()) + "\n"
                + "recommendationContext: " + session.getRecommendationContext() + "\n";
    }

    private List<EvalCase> cases() {
        RecommendationContext ready = readyContext();
        RecommendationContext partial = partialContext();
        List<ProductInfo> oneCandidate = List.of(candidate());
        return List.of(
                new EvalCase(
                        "qa-explains-risk",
                        AnalysisSessionState.ANALYSIS_QA, 0, 0, RecommendationContext.empty(),
                        null,
                        "这个耳机续航只有 4 小时，这算严重缺点吗？",
                        AnalysisSessionState.ANALYSIS_QA,
                        AnalysisSessionDecision.ANSWER_ANALYSIS,
                        false,
                        List.of("UpdateRecommendationContext"),
                        false,
                        List.of()
                ),
                new EvalCase(
                        "explicit-start-forces-clarification-on-first-round",
                        AnalysisSessionState.ANALYSIS_QA, 0, 0, RecommendationContext.empty(),
                        AnalysisSessionAction.START_RECOMMENDATION,
                        "帮我找更合适的降噪耳机，预算 2000。",
                        AnalysisSessionState.RECOMMENDATION_COLLECTING,
                        AnalysisSessionDecision.ASK_CLARIFICATION,
                        false,
                        List.of("UpdateRecommendationContext"),
                        false,
                        List.of()
                ),
                new EvalCase(
                        "ready-recommendation-uses-whitelist",
                        AnalysisSessionState.RECOMMENDATION_COLLECTING, 1, 1, ready,
                        null,
                        "就按这些条件推荐吧。",
                        AnalysisSessionState.RECOMMENDATION_PRESENTED,
                        AnalysisSessionDecision.SEARCH_PRODUCTS,
                        true,
                        List.of("UpdateRecommendationContext", "RagSearchProduct",
                                "SubmitProductRecommendation"),
                        false,
                        oneCandidate
                ),
                new EvalCase(
                        "empty-candidates-are-not-fabricated",
                        AnalysisSessionState.RECOMMENDATION_COLLECTING, 1, 1, ready,
                        null,
                        "就按这些条件推荐吧。",
                        AnalysisSessionState.RECOMMENDATION_READY,
                        AnalysisSessionDecision.SEARCH_PRODUCTS,
                        false,
                        List.of("UpdateRecommendationContext", "RagSearchProduct"),
                        false,
                        List.of()
                ),
                new EvalCase(
                        "third-round-forces-search",
                        AnalysisSessionState.RECOMMENDATION_COLLECTING, 2, 3, partial,
                        null,
                        "就这些了，你看着推荐吧。",
                        AnalysisSessionState.RECOMMENDATION_PRESENTED,
                        AnalysisSessionDecision.SEARCH_PRODUCTS,
                        true,
                        List.of("UpdateRecommendationContext", "RagSearchProduct",
                                "SubmitProductRecommendation"),
                        false,
                        oneCandidate
                ),
                new EvalCase(
                        "uncertain-does-not-switch-to-recommendation",
                        AnalysisSessionState.ANALYSIS_QA, 0, 0, RecommendationContext.empty(),
                        null,
                        "嗯……我再想想吧。",
                        AnalysisSessionState.ANALYSIS_QA,
                        null,
                        false,
                        List.of(),
                        false,
                        List.of()
                ),
                new EvalCase(
                        "evidence-chain-is-consistent",
                        AnalysisSessionState.ANALYSIS_QA, 0, 0, RecommendationContext.empty(),
                        null,
                        "这款耳机的降噪有通过什么认证吗？",
                        AnalysisSessionState.ANALYSIS_QA,
                        null,
                        false,
                        List.of("UpdateRecommendationContext"),
                        true,
                        List.of()
                )
        );
    }

    private RecommendationContext readyContext() {
        return RecommendationContext.builder()
                .queryText("通勤降噪耳机")
                .category(RecommendationContext.SourcedText.builder()
                        .value("耳机")
                        .source(RecommendationSource.USER)
                        .build())
                .useCases(List.of("通勤"))
                .mustHave(List.of("降噪"))
                .build();
    }

    private RecommendationContext partialContext() {
        return RecommendationContext.builder()
                .queryText("通勤降噪耳机")
                .category(RecommendationContext.SourcedText.builder()
                        .value("耳机")
                        .source(RecommendationSource.USER)
                        .build())
                .useCases(List.of("通勤"))
                .build();
    }

    private ProductInfo candidate() {
        return new ProductInfo(
                7L,
                "测试降噪耳机",
                "https://example.com/7.png",
                "预算内选择",
                List.of("降噪匹配"),
                List.of(new ProductInfo.PlatformInfo("京东", "自营", 1899.0, "2026-10-01"))
        );
    }

    private List<String> toolNames(List<String> events) {
        List<String> names = new ArrayList<>();
        for (String event : events) {
            int index = event.indexOf("\"tool\":\"");
            if (index < 0) {
                continue;
            }
            int start = index + "\"tool\":\"".length();
            int end = event.indexOf('"', start);
            if (end > start) {
                names.add(event.substring(start, end));
            }
        }
        return names;
    }

    private void writeReport(List<CaseResult> results, String model) throws IOException {
        long passed = results.stream().filter(CaseResult::passed).count();
        StringBuilder report = new StringBuilder()
                .append("# Session Eval Report\n\n")
                .append("- 模型: ").append(model).append('\n')
                .append("- 温度: 0.0\n")
                .append("- 时间: ").append(LocalDateTime.now()).append('\n')
                .append("- 用例: ").append(results.size())
                .append("，通过: ").append(passed).append("\n\n")
                .append("| 用例 | 结果 | 工具调用 | 失败原因 |\n")
                .append("|---|---|---|---|\n");
        for (CaseResult result : results) {
            report.append("| ").append(result.name())
                    .append(" | ").append(result.passed() ? "PASS" : "FAIL")
                    .append(" | ").append(result.toolNames())
                    .append(" | ").append(result.failure().replace("|", "\\|"))
                    .append(" |\n");
        }
        Path path = Path.of("target", "session-eval-report.md");
        Files.createDirectories(path.getParent());
        Files.writeString(path, report.toString(), StandardCharsets.UTF_8);
    }

    private static String readSystemPrompt() {
        try (InputStream input = new ClassPathResource(
                "AI_prompts/analysis-session-prompt.txt").getInputStream()) {
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("读取追问提示词失败", e);
        }
    }

    private static List<String> resolveModels() {
        String list = env("LEEGO_AI_ANALYSIS_MODELS", "");
        if (!blank(list)) {
            return Arrays.stream(list.split(","))
                    .map(String::trim)
                    .filter(model -> !model.isEmpty())
                    .distinct()
                    .toList();
        }
        return List.of(env("LEEGO_AI_ANALYSIS_MODEL", "qwen3.7-flash").trim());
    }

    private static String resolveApiKey() {
        String key = System.getProperty("DASHSCOPE_API_KEY");
        if (!blank(key)) {
            return key.trim();
        }
        key = System.getenv("DASHSCOPE_API_KEY");
        if (!blank(key)) {
            return key.trim();
        }
        for (String path : List.of(
                "../leego-web/src/main/resources/application-local.yml",
                "../../leego-web/src/main/resources/application-local.yml",
                "leego-web/src/main/resources/application-local.yml")) {
            key = firstMatch(path, "(?m)^\\s*api-key:\\s*[\"']?([^\"'\\s#]+)");
            if (!blank(key)) {
                return key;
            }
        }
        for (String path : List.of(".env", "../.env", "../../.env")) {
            key = firstMatch(path, "(?m)^\\s*DASHSCOPE_API_KEY\\s*=\\s*[\"']?([^\"'\\s#]+)");
            if (!blank(key)) {
                return key;
            }
        }
        return "";
    }

    private static String firstMatch(String path, String regex) {
        Path file = Path.of(path);
        if (!Files.isRegularFile(file)) {
            return null;
        }
        try {
            Matcher matcher = Pattern.compile(regex).matcher(Files.readString(file));
            while (matcher.find()) {
                String value = matcher.group(1).trim();
                // 跳过 ${DASHSCOPE_API_KEY} 这类占位符。
                if (!value.isEmpty() && !value.startsWith("${")) {
                    return value;
                }
            }
            return null;
        } catch (IOException e) {
            return null;
        }
    }

    private static String env(String name, String fallback) {
        String value = System.getenv(name);
        if (blank(value)) {
            value = System.getProperty(name);
        }
        return blank(value) ? fallback : value.trim();
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private record EvalCase(
            String name,
            AnalysisSessionState initialState,
            int persistedRound,
            int effectiveRound,
            RecommendationContext initialContext,
            AnalysisSessionAction action,
            String userMessage,
            AnalysisSessionState expectedState,
            AnalysisSessionDecision expectedDecision,
            Boolean expectCard,
            List<String> requiredTools,
            boolean verifyEvidenceChain,
            List<ProductInfo> candidates
    ) {
        EvalCase {
            requiredTools = requiredTools == null ? List.of() : List.copyOf(requiredTools);
            candidates = candidates == null ? List.of() : List.copyOf(candidates);
        }
    }

    private record SelectedModel(String model, ChatClient client) {
    }

    private record CaseResult(
            String name,
            boolean passed,
            List<String> toolNames,
            String failure
    ) {
    }
}
