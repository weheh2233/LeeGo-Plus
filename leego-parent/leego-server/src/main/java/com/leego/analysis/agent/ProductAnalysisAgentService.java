package com.leego.analysis.agent;

import com.leego.analysis.scoring.LigouCalculationResult;
import com.leego.analysis.scoring.LigouScoreInput;
import com.leego.analysis.scoring.LigouValueCalculator;
import com.leego.analysis.support.EvidenceItem;
import com.leego.analysis.support.EvidenceSearchService;
import com.leego.analysis.support.StructuredOutputJsonParser;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.converter.BeanOutputConverter;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;

@Slf4j
@Service
public class ProductAnalysisAgentService {

    private final ChatClient analysisChatClient;
    private final EvidenceSearchService evidenceSearchService;
    private final LigouValueCalculator calculator;
    private final StructuredOutputJsonParser jsonParser;

    /**
     * 只用来生成 JSON schema 说明，实际解析走 jsonParser，避免 BeanOutputConverter 遇到裸引号直接失败。
     */
    private final BeanOutputConverter<ProductAnalysisAgentResult> outputConverter =
            new BeanOutputConverter<>(ProductAnalysisAgentResult.class);

    @Value("classpath:AI_prompts/product-analysis-prompt.txt")
    private Resource legacyPrompt;

    private String systemPrompt;

    public ProductAnalysisAgentService(
            @Qualifier("analysisChatClient") ChatClient analysisChatClient,
            EvidenceSearchService evidenceSearchService,
            LigouValueCalculator calculator,
            StructuredOutputJsonParser jsonParser
    ) {
        this.analysisChatClient = analysisChatClient;
        this.evidenceSearchService = evidenceSearchService;
        this.calculator = calculator;
        this.jsonParser = jsonParser;
    }

    @PostConstruct
    void loadSystemPrompt() {
        try {
            systemPrompt = new String(legacyPrompt.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            log.warn("商品分析 Prompt 读取失败，使用内置规则", e);
            systemPrompt = agentRules();
        }
    }

    public AgentRun analyze(AnalysisContext context) {
        long startNanos = System.nanoTime();
        com.leego.analysis.agent.AnalysisAgentTools tools = new com.leego.analysis.agent.AnalysisAgentTools(context, evidenceSearchService, calculator);
        // analysisAgent 的调用：先拿原始文本自己解析，模型输出 JSON 非法时还能本地修复或重试一次
        long modelStartNanos = System.nanoTime();
        ChatResponse response = analysisChatClient.prompt()
                .system(systemPrompt)
                .user(buildUserPrompt(context) + "\n\n" + outputConverter.getFormat())
                .tools(tools)
                .call()
                .chatResponse();
        String rawOutput = response.getResult().getOutput().getText();
        logModelUsage("analysis", context.productId(), response, modelStartNanos);

        long parseStartNanos = System.nanoTime();
        ProductAnalysisAgentResult result = parseOrRepair(rawOutput, context.productId());
        long parseElapsedMs = elapsedMillis(parseStartNanos);

        if (result == null || result.scores() == null) {
            throw new IllegalStateException("模型未返回可计算的 U/M 分项评分");
        }
        LigouCalculationResult calculation = tools.calculationResult();
        if (calculation == null) {
            if (context.budget() == null) {
                log.info("商品分析进入无预算模式，后端不调用理购值工具: productId={}", context.productId());
                calculation = calculator.calculate(result.scores(), context.minPrice(), null);
            } else {
                log.warn("模型未调用理购值工具，后端执行同一受控函数作为兜底: productId={}", context.productId());
                calculation = tools.calculateLigouValue(result.scores());
            }
        }

        log.info("商品分析 Agent 完成: productId={}, evidenceSearchCount={}, parseAndRepairMs={}, elapsedMs={}",
                context.productId(), tools.evidenceSearchCount(), parseElapsedMs, elapsedMillis(startNanos));

        List<String> usedEvidenceIds = filterUsedEvidenceIds(
                result.usedEvidenceIds(), tools.returnedEvidenceIds());
        ProductAnalysisAgentResult normalized = new ProductAnalysisAgentResult(
                nullToEmpty(result.analysis()),
                result.legalWarning(),
                result.culturalHeritage(),
                result.zeroCostAlternative(),
                safeList(result.risks()),
                safeList(result.alternatives()),
                result.scores(),
                usedEvidenceIds,
                safeList(result.missingEvidence())
        );
        return new AgentRun(
                normalized,
                calculation,
                tools.calculationInput() == null ? result.scores() : tools.calculationInput(),
                tools.usedEvidence(usedEvidenceIds)
        );
    }

    private String buildUserPrompt(AnalysisContext context) {
        String budgetText = context.budget() == null
                ? "无预算（NO_BUDGET）"
                : context.budget().toPlainString();
        return "本次只分析一个商品。\n"
                + "用户搜索意图：" + context.normalizedQuery() + "\n"
                + "用户预算（服务端事实，不可修改）：" + budgetText + "\n"
                + "商品ID：" + context.productId() + "\n"
                + "ProductContent：\n" + context.productContent();
    }

    /**
     * 本地解析失败（通常是字符串值里出现未转义双引号）后，让模型只做一次格式重写。
     * 重写阶段不挂工具，避免重复触发 searchEvidence / calculateLigouValue。
     */
    private ProductAnalysisAgentResult parseOrRepair(String rawOutput, Long productId) {
        try {
            return jsonParser.parse(rawOutput, ProductAnalysisAgentResult.class);
        } catch (RuntimeException parseFailure) {
            if (rawOutput == null || rawOutput.isBlank()) {
                throw parseFailure;
            }
            log.warn("模型输出不是合法 JSON，请求模型重写一次: productId={}, reason={}",
                    productId, parseFailure.getMessage());
            long modelStartNanos = System.nanoTime();
            ChatResponse response = analysisChatClient.prompt()
                    .system(systemPrompt)
                    .user(buildRepairPrompt(rawOutput, parseFailure))
                    .call()
                    .chatResponse();
            String repairedOutput = response.getResult().getOutput().getText();
            logModelUsage("json-repair", productId, response, modelStartNanos);
            return jsonParser.parse(repairedOutput, ProductAnalysisAgentResult.class);
        }
    }

    private String buildRepairPrompt(String rawOutput, RuntimeException parseFailure) {
        return "你上一次的输出无法被 JSON 解析，错误原因：" + parseFailure.getMessage() + "\n"
                + "请按下列结构原样重写为一个合法 JSON 对象，内容保持不变，不要新增解释或 Markdown 代码块标记。\n"
                + "JSON 字符串值内部禁止出现未转义的英文双引号，需要引用或强调的词请改用中文引号「」。\n"
                + outputConverter.getFormat() + "\n"
                + "需要重写的原文：\n"
                + rawOutput;
    }
//无法读取具体prompt文档时的降级策略
    private String agentRules() {
        return """
                你现在执行单商品 Agent 深度分析。
                1. 先完整阅读 ProductContent、搜索意图、预算和价格，再开始分析；后端不会预先把 RAG 证据塞给你。
                1.1 如果预算为空，进入 NO_BUDGET 模式：不得假设预算，不得补造预算适配分，也不得调用 calculateLigouValue；只输出可解释分析、U、可选 W、风险、证据和替代方案。
                2. 只有当具体商品事实、法规风险或其他关键结论缺少可靠资料时，才调用 searchEvidence。你必须在内部判断返回证据是否相关、能否支持结论；无关证据不得引用。必要时改写 query 后再检索一次，最多两次。
                3. 最终 usedEvidenceIds 只能填写本次 searchEvidence 返回且你实际采用的 evidenceId。没有可用证据就填写 missingEvidence，不编造证据 ID。不要输出自检过程或思考过程。
                4. 有在售报价时必须给出 U 和 M 的全部分项分数；无在售报价时 marketFit 为 null。只有有足够市场资料时才给 W。预算为空时不得调用 calculateLigouValue；预算存在时完成评分后必须调用 calculateLigouValue 一次，不能自行计算最终理购值、K 或等级。
                5. 输出严格为结构化对象，字段为 analysis、legalWarning、culturalHeritage、zeroCostAlternative、risks、alternatives、scores、usedEvidenceIds、missingEvidence。scores 必须包含 utility、marketFit，marketPerformance 可为 null。法律警示没有可靠条文时只能描述风险，不得编造法条。只输出 JSON 对象本身，不要代码块标记；字符串值内不得出现未转义的英文双引号，需要引用时用中文引号「」。
                6. 可以使用预训练知识解释一般常识，但必须把商品表事实、证据事实、一般知识和推断区分清楚；商品具体参数、销量、品牌历史和具体法律条文没有可靠来源时要明确资料不足。
                """;
    }

    private List<String> filterUsedEvidenceIds(List<String> requested, Set<String> returned) {
        if (requested == null || requested.isEmpty() || returned.isEmpty()) {
            return List.of();
        }
        return requested.stream().filter(returned::contains).distinct().toList();
    }

    private List<String> safeList(List<String> values) {
        return values == null ? List.of() : List.copyOf(values);
    }

    private String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private long elapsedMillis(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000;
    }

    private void logModelUsage(String phase, Long productId, ChatResponse response, long startNanos) {
        var usage = response.getMetadata().getUsage();
        log.info("商品分析模型调用: productId={}, phase={}, elapsedMs={}, promptTokens={}, completionTokens={}, totalTokens={}",
                productId, phase, elapsedMillis(startNanos),
                usage == null ? null : usage.getPromptTokens(),
                usage == null ? null : usage.getCompletionTokens(),
                usage == null ? null : usage.getTotalTokens());
    }

    public record AgentRun(
            ProductAnalysisAgentResult result,
            LigouCalculationResult calculation,
            LigouScoreInput calculationInput,
            List<EvidenceItem> usedEvidence
    ) {
    }
}
