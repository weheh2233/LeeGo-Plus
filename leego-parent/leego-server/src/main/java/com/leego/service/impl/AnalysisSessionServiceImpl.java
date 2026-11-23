package com.leego.service.impl;

import com.leego.analysis.session.state.AnalysisSessionTurnPersistenceService;
import com.leego.dto.AnalysisSessionMessageRequest;
import com.leego.analysis.session.state.AnalysisSessionAction;
import com.leego.analysis.session.agent.AnalysisSessionAgentTools;
import com.leego.analysis.session.agent.AnalysisSessionAgentToolsFactory;
import com.leego.analysis.session.state.AnalysisSessionRoundResolver;
import com.leego.analysis.session.state.AnalysisSessionState;
import com.leego.analysis.session.state.AnalysisSessionTurnContext;
import com.leego.analysis.session.state.AnalysisSessionTurnContextFactory;
import com.leego.analysis.session.message.AnalysisSessionUserMessageMetadataCodec;
import com.leego.analysis.session.state.AnalysisSessionTurnSnapshot;
import com.leego.entity.AnalysisSession;
import com.leego.entity.AnalysisSessionMessage;
import com.leego.entity.Product;
import com.leego.entity.ProductAiAnalysis;
import com.leego.mapper.AnalysisSessionMapper;
import com.leego.mapper.AnalysisSessionMessageMapper;
import com.leego.mapper.ProductAiAnalysisMapper;
import com.leego.mapper.ProductMapper;
import com.leego.records.AnalysisSessionHistoryVO;
import com.leego.records.AnalysisSessionMessageVO;
import com.leego.records.AnalysisSessionVO;
import com.leego.records.VipPermissionVO;
import com.leego.service.AnalysisSessionService;
import com.leego.service.VipPermissionService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import reactor.core.Disposable;
import reactor.core.publisher.Flux;
import reactor.util.retry.Retry;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

@Slf4j
@Service
public class AnalysisSessionServiceImpl implements AnalysisSessionService {

    private static final int MAX_USER_MESSAGES = 30;
    private static final int MAX_HISTORY_MESSAGES = 20;

    private final AnalysisSessionMapper sessionMapper;
    private final AnalysisSessionMessageMapper messageMapper;
    private final ProductAiAnalysisMapper analysisMapper;
    private final ProductMapper productMapper;
    private final VipPermissionService vipPermissionService;
    private final ChatClient analysisSessionChatClient;
    private final ChatMemory analysisSessionChatMemory;
    private final AnalysisSessionTurnContextFactory turnContextFactory;
    private final AnalysisSessionRoundResolver roundResolver;
    private final AnalysisSessionAgentToolsFactory agentToolsFactory;
    private final AnalysisSessionUserMessageMetadataCodec userMessageMetadataCodec;
    private final AnalysisSessionTurnPersistenceService turnPersistenceService;
    private final Resource promptResource;
    private final long sseTimeoutMillis;//sse超时时间断开
    private final long heartbeatIntervalMillis;//心跳时间
    private final long modelIdleTimeoutMillis;//模型响应超时
    private final int modelMaxRetries;//模型最大重试数
    private final long modelRetryBackoffMillis;//模型重试退避时间

    public AnalysisSessionServiceImpl(
            AnalysisSessionMapper sessionMapper,
            AnalysisSessionMessageMapper messageMapper,
            ProductAiAnalysisMapper analysisMapper,
            ProductMapper productMapper,
            VipPermissionService vipPermissionService,
            @Qualifier("analysisSessionChatClient") ChatClient analysisSessionChatClient,
            @Qualifier("analysisSessionChatMemory") ChatMemory analysisSessionChatMemory,
            AnalysisSessionTurnContextFactory turnContextFactory,
            AnalysisSessionRoundResolver roundResolver,
            AnalysisSessionAgentToolsFactory agentToolsFactory,
            AnalysisSessionUserMessageMetadataCodec userMessageMetadataCodec,
            AnalysisSessionTurnPersistenceService turnPersistenceService,
            @Value("classpath:AI_prompts/analysis-session-prompt.txt") Resource promptResource,
            @Value("${leego.analysis.session.sse-timeout-millis:180000}") long sseTimeoutMillis,
            @Value("${leego.analysis.session.heartbeat-interval-millis:15000}") long heartbeatIntervalMillis,
            @Value("${leego.analysis.session.model-idle-timeout-millis:60000}") long modelIdleTimeoutMillis,
            @Value("${leego.analysis.session.model-max-retries:1}") int modelMaxRetries,
            @Value("${leego.analysis.session.model-retry-backoff-millis:1000}") long modelRetryBackoffMillis
    ) {
        this.sessionMapper = sessionMapper;
        this.messageMapper = messageMapper;
        this.analysisMapper = analysisMapper;
        this.productMapper = productMapper;
        this.vipPermissionService = vipPermissionService;
        this.analysisSessionChatClient = analysisSessionChatClient;
        this.analysisSessionChatMemory = analysisSessionChatMemory;
        this.turnContextFactory = turnContextFactory;
        this.roundResolver = roundResolver;
        this.agentToolsFactory = agentToolsFactory;
        this.userMessageMetadataCodec = userMessageMetadataCodec;
        this.turnPersistenceService = turnPersistenceService;
        this.promptResource = promptResource;
        this.sseTimeoutMillis = Math.max(30_000L, sseTimeoutMillis);
        this.heartbeatIntervalMillis = Math.max(1_000L, heartbeatIntervalMillis);
        this.modelIdleTimeoutMillis = Math.max(1_000L, modelIdleTimeoutMillis);
        this.modelMaxRetries = Math.max(0, modelMaxRetries);
        this.modelRetryBackoffMillis = Math.max(100L, modelRetryBackoffMillis);
    }

    @Override
    public VipPermissionVO checkPermission(Long userId) {
        return vipPermissionService.check(userId);
    }

    @Override
    @Transactional
    public AnalysisSessionVO getOrCreate(Long userId, String analysisId) {
        requireLogin(userId);
        if (analysisId == null || analysisId.isBlank()) {
            throw new IllegalArgumentException("分析ID不能为空");
        }
        // 分析结果是可共享的 artifact：会话归属看 session.user_id，不要求 analysis 属于当前用户。
        ProductAiAnalysis analysis = requireExistingAnalysis(analysisId);

        AnalysisSession session = sessionMapper.selectByUserIdAndAnalysisId(userId, analysis.getAnalysisId());
        if (session == null) {
            // 每次打开分析页都会生成新的 analysisId，但同一「用户+商品+搜索」应复用同一会话，
            // 否则从历史/原页面反复进入时永远新建空会话，历史追问无法恢复。
            session = sessionMapper.selectByProductQueryUser(
                    userId, analysis.getProductId(), analysis.getQueryId());
            log.info("VIP追问按商品上下文复用会话: userId={}, productId={}, queryId={}, sessionId={}",
                    userId, analysis.getProductId(), analysis.getQueryId(),
                    session == null ? null : session.getSessionId());
        }
        if (session == null) {
            vipPermissionService.requireVip(userId);
            AnalysisSession created = new AnalysisSession();
            created.setSessionId(newBusinessId("as_"));
            created.setAnalysisId(analysis.getAnalysisId());
            created.setUserId(userId);
            created.setState(AnalysisSessionState.ANALYSIS_QA.name());
            created.setRecommendationContext("{}");
            created.setRoundCount(0);
            created.setUserMessageCount(0);
            created.setStatus(1);
            try {
                sessionMapper.insert(created);
                session = sessionMapper.selectByUserIdAndAnalysisId(userId, analysis.getAnalysisId());
            } catch (DuplicateKeyException ignored) {
                //DuplicateKeyException 是并发兜底。两个请求同时创建会话时，数据库唯一索引只允许一个成功，
                session = sessionMapper.selectByUserIdAndAnalysisId(userId, analysis.getAnalysisId());
            }
        }
        //如果上面创建之后再次检验还为空的话
        if (session == null) {
            throw new IllegalStateException("追问会话创建失败");
        }
        return toSessionVO(session, vipPermissionService.check(userId));
    }

    /**
     * 获取分析会话历史记录
     * @param userId
     * @param sessionId
     * @param before
     * @param limit
     * @return AnalysisSessionHistoryVO
     */
    @Override
    public AnalysisSessionHistoryVO history(Long userId, String sessionId, Long before, Integer limit) {
        AnalysisSession session = requireOwnedSession(userId, sessionId);
        int pageSize = limit == null ? 30 : Math.max(1, Math.min(limit, 30));
        List<AnalysisSessionMessage> messages = before == null
                ? messageMapper.selectLatest(session.getId(), pageSize + 1)
                : messageMapper.selectBeforeCursor(session.getId(), before, pageSize + 1);

        boolean hasMore = messages.size() > pageSize;
        if (hasMore) {
            messages = new ArrayList<>(messages.subList(0, pageSize));
        } else {
            messages = new ArrayList<>(messages);
        }
        Long nextCursor = hasMore && !messages.isEmpty() ? messages.get(messages.size() - 1).getId() : null;
        Collections.reverse(messages);//Mapper 按 id DESC 查询，返回前再 reverse()，因此前端最终看到按时间正序排列的消息
        return new AnalysisSessionHistoryVO(messages.stream().map(this::toMessageVO).toList(), hasMore, nextCursor);
    }

    @Override
    @Transactional
    public SseEmitter send(Long userId, String sessionId, AnalysisSessionMessageRequest request) {
        requireLogin(userId);
        vipPermissionService.requireVip(userId);
        if (request == null) {
            throw new IllegalArgumentException("消息请求不能为空");
        }
        AnalysisSessionAction requestAction = parseAction(request.getAction());
        String requestContent = normalizeRequestContent(request.getContent(), requestAction);

        if (request.getClientRequestId() == null || request.getClientRequestId().isBlank()) {
            throw new IllegalArgumentException("客户端请求ID不能为空");
        }
        if (request.getClientRequestId().length() > 64) {
            throw new IllegalArgumentException("客户端请求ID不能超过64位");
        }

        AnalysisSession session = sessionMapper.selectBySessionIdForUpdate(sessionId);
        requireSessionOwner(userId, session);
        AnalysisSessionMessage userMessage = messageMapper.selectByClientRequestIdAndRole(
                session.getId(), request.getClientRequestId(), "USER");
        AnalysisSessionMessage existingAssistant = messageMapper.selectByClientRequestIdAndRole(
                session.getId(), request.getClientRequestId(), "ASSISTANT");
        if (userMessage != null) {
            if (!requestContent.equals(userMessage.getContent())) {
                throw new IllegalStateException("同一客户端请求ID不能对应不同消息内容");
            }
            AnalysisSessionAction persistedAction =
                    userMessageMetadataCodec.readAction(userMessage.getPayloadJson());
            if (persistedAction != requestAction) {
                throw new IllegalStateException("同一客户端请求ID不能对应不同消息动作");
            }
        }
        if (existingAssistant != null && !"FAILED".equals(existingAssistant.getStatus())) {
            return replay(existingAssistant);
        }
        if (userMessage == null && (!Integer.valueOf(1).equals(session.getStatus())
                || session.getUserMessageCount() == null
                || session.getUserMessageCount() >= MAX_USER_MESSAGES)) {
            throw new IllegalStateException("本次分析已达到30条追问上限，请重新发起商品分析");
        }
        if (sessionMapper.countGeneratingAssistant(session.getId()) > 0) {
            throw new IllegalStateException("当前会话已有回复正在生成，请等待完成");
        }

        if (userMessage == null) {
            userMessage = newMessage(session.getId(), request.getClientRequestId(), "USER", "COMPLETED");
            userMessage.setContent(requestContent);
            userMessage.setPayloadJson(userMessageMetadataCodec.write(requestAction));
            messageMapper.insert(userMessage);
            if (sessionMapper.incrementUserMessageCount(session.getId()) != 1) {
                throw new IllegalStateException("本次分析已达到30条追问上限，请重新发起商品分析");
            }
        }

        AnalysisSessionMessage assistantMessage;
        if (existingAssistant == null) {
            assistantMessage = newMessage(
                    session.getId(), request.getClientRequestId(), "ASSISTANT", "GENERATING");
            assistantMessage.setContent("");
            messageMapper.insert(assistantMessage);
        } else {
            assistantMessage = existingAssistant;
            assistantMessage.setContent("");
            assistantMessage.setMessageType("TEXT");
            assistantMessage.setPayloadJson(null);
            assistantMessage.setUsedEvidenceIds(null);
            assistantMessage.setToolSummary(null);
            assistantMessage.setStatus("GENERATING");
            messageMapper.updateResult(assistantMessage);
        }

        ProductAiAnalysis analysis = requireExistingAnalysis(session.getAnalysisId());
        Product currentProduct = productMapper.selectById(analysis.getProductId());
        if (currentProduct == null) {
            throw new IllegalStateException("首次分析关联的商品不存在");
        }
        List<AnalysisSessionMessage> history = latestCompletedMessages(session.getId(), userMessage.getId());
        SseEmitter emitter = new SseEmitter(sseTimeoutMillis);
        AnalysisSessionMessage finalUserMessage = userMessage;
        AnalysisSessionAction finalRequestAction = requestAction;
        String inheritedCategory = currentProduct.getCategory();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {//回调函数(钩子函数)
            @Override
            public void afterCommit() {
                generate(
                        emitter, session, analysis, history, finalUserMessage, assistantMessage,
                        userId, finalRequestAction, inheritedCategory);
            }
        });
        return emitter;
    }//1. 进入 send()，Spring 开启数据库事务
     //2. 写入用户消息
     //3. 写入 GENERATING 助手消息
     //4. 注册 afterCommit 回调
     //5. send() 返回
     //6. Spring 提交数据库事务
     //7. 提交成功
     //8. 自动调用 afterCommit()
     //9. generate() 开始调用 AI，并通过 SSE 输出

    //防止数据库事务还没有提交。如果 AI 已经开始生成，但事务随后提交失败，导致前端已经看到 AI 回答但数据库里没有用户消息和助手消息
    //现在通过 afterCommit() 可以保证：
    //数据库提交成功 → 才调用 AI
    //数据库回滚失败 → 不调用 AI
    //todo:这样对性能有什么影响？耽误高并发吗


//这才是涉及到生成ai回复的主要函数
    private void generate(
            SseEmitter emitter,
            AnalysisSession session,
            ProductAiAnalysis analysis,
            List<AnalysisSessionMessage> history,
            AnalysisSessionMessage userMessage,
            AnalysisSessionMessage assistantMessage,
            Long userId,
            AnalysisSessionAction requestAction,
            String inheritedCategory
    ) {
        AtomicBoolean finished = new AtomicBoolean(false);//设置一个线程安全的布尔值初始值为false
        //：保证成功、失败、超时只能有一个最终状态。
        //可以理解为线程安全的boolean finished = false; 防并发错误
        //它最重要的方法是：
        //finished.compareAndSet(false, true)   <-原子操作，只有一个线程能成功，所以 finished 实际上是“最终状态锁”。
        //含义是：
        //只有当前值还是 false 时，才将其改成 true，并返回 true。否则不修改返回false。
        // 在项目里就是当模型完成、失败或超时时，会尝试执行这个函数来标明结束（只是代表本次请求的处理结束了）


        AtomicReference<Disposable> subscription = new AtomicReference<>();//保存模型流订阅，以便超时时取消。
//Disposable 是 Reactor 框架里的一个“订阅控制对象”。模型的流式输出可以理解成一条数据流：
//模型 → 片段1 → 片段2 → 片段3 → 片段4 → 完成
//调用：.subscribe(...)  -》参见第282行关于analysisSessionChatClient.prompt()......
//就是订阅这条数据流。订阅成功后，Reactor 会返回一个 Disposable，它相当于这次订阅的“控制手柄”。
//最重要的操作是：disposable.dispose();
//它表示：取消这次订阅，不再继续接收后面的模型输出。
// dispose() 的准确含义是“取消订阅”，不一定能保证已经发给上游模型供应商的 HTTP 请求立刻停止。
// 它至少可以让当前 Reactor 流停止消费和转发后续结果；底层网络请求是否完全取消，还取决于具体模型客户端的实现
//在业务里就是当消费完后、超时或断线时取消模型流


        StringBuffer answer = new StringBuffer();
        AtomicBoolean hasOutput = new AtomicBoolean(false);//看模型是否已经开始输出答案，影响消息流重试与否
        AtomicReference<Disposable> heartbeatSubscription = new AtomicReference<>();//这个就是心跳流订阅了吧


        emitter.onTimeout(() -> abortGeneration(
                emitter, assistantMessage, answer.toString(), "SSE连接超时",
                finished, subscription, heartbeatSubscription));
        emitter.onError(error -> {
            log.debug("VIP追问SSE连接异常: messageId={}", assistantMessage.getMessageId(), error);
            abortGeneration(emitter, assistantMessage, answer.toString(), "SSE连接中断",
                    finished, subscription, heartbeatSubscription);
        });
        emitter.onCompletion(() -> abortGeneration(
                emitter, assistantMessage, answer.toString(), "SSE连接已关闭",
                finished, subscription, heartbeatSubscription));

        //sse心跳
       // Flux.interval(...) 会定时产生信号。每产生一次信号，就调用：sendHeartbeat        -》相当于设个定时器壳子装在流上
        Disposable heartbeat = Flux.interval(Duration.ofMillis(heartbeatIntervalMillis))
                .subscribe(ignored -> {
                    if (finished.get()) {//如果已经结束就关闭定时器 不发心跳
                        return;
                    }
                    try {
                        sendHeartbeat(emitter);
                    } catch (Exception e) {
                        log.debug("VIP追问SSE心跳失败: messageId={}", assistantMessage.getMessageId(), e);
                        abortGeneration(emitter, assistantMessage, answer.toString(), "SSE连接中断",
                                finished, subscription, heartbeatSubscription);
                    }
                });
        storeSubscription(heartbeatSubscription, heartbeat, finished);//存心跳流的取消句柄（disposable）

//进入对llm消息的处理
        try {
            sendEvent(emitter, "status", Map.of("phase", "thinking", "message", "正在结合分析结果理解问题"));

            String conversationId = "vip-analysis:" + userId + ":" + session.getSessionId();
            String currentQuestion=userMessage.getContent();

            // Redis 为空时，用 MySQL 已完成历史回填
            seedMemoryFromMySql(conversationId, history);
            int effectiveRoundCount = roundResolver.effectiveRoundCount(session, history);
            AnalysisSessionTurnContext turnContext = turnContextFactory.create(session, effectiveRoundCount);

//普通变量 + 线程安全保证 = Atomic变量，不需要手动 synchronized，性能更好。
            AtomicReference<AnalysisSessionAgentTools> activeAgentTools = new AtomicReference<>();

            String systemPrompt = readSystemPrompt() + "\n\n" + buildAnalysisContext(
                    session, analysis, inheritedCategory, requestAction, effectiveRoundCount);

//Flux.defer 的意义是：
//每次重新订阅模型流时，重新创建一套 Tool 状态。
//否则第一次尝试已经提交过决策，第二次重试可能错误地复用第一次的 decisionSubmitted=true
            Flux<String> modelContent = Flux.defer(() -> {
                        AnalysisSessionAgentTools tools =
                                agentToolsFactory.create(turnContext, requestAction, inheritedCategory,
                                        analysis.getProductId());
                        activeAgentTools.set(tools);
                        return analysisSessionChatClient.prompt()
                                .system(systemPrompt)
                                .user(currentQuestion)
                                .advisors(advisor -> advisor.param(ChatMemory.CONVERSATION_ID, conversationId))
                                .tools(tools)
                                .stream()
                                .content();
                    })
                    .timeout(Duration.ofMillis(modelIdleTimeoutMillis));//设置响应超时时间
            if (modelMaxRetries > 0) {
                //retryWhen 给这个流增加重试能力。Retry.backoff 表示失败后等待一段时间再重试。
                // retryWhen 不是把旧流继续播放，而是失败后重新订阅整个模型调用。
                modelContent = modelContent.retryWhen(Retry.backoff(//modelMaxRetries是backoff的的第一个参数，代表MaxAttempts
                                modelMaxRetries, Duration.ofMillis(modelRetryBackoffMillis))//Duration 是 Java 里的“时间长度”对象
                        .filter(error -> AnalysisSessionRetryPolicy.shouldRetry(error, hasOutput.get()))//过滤出应该重试的
                        .doBeforeRetry(signal -> log.warn(  //重试前先做的事（Flux.retrywhen内部方法）,先写日志
                                "VIP追问模型流准备重试: messageId={}, retry={}, cause={}",
                                assistantMessage.getMessageId(), signal.totalRetries() + 1,
                                signal.failure().toString()))
                        .onRetryExhaustedThrow((retryBackoffSpec,signal) -> signal.failure()));//这段代码只在“允许的重试次数已经全部用完”时执行：
                //spec是当前重试配置（没用到，我们只需要把最后一次模型异常原样抛出去让下游捕获,但是因为lamada表达式不能只填第二个形参），例如最大重试次数、退避时间。
                // signal是本次重试状态，包含.failure()和.totalRetries()
                // 它虽然叫 onRetryExhaustedThrow，但 Lambda 里不是直接写 throw，而是返回一个 Throwable：(spec, signal) -> signal.failure()
                //Reactor 会替你把这个返回的异常继续向下游抛出，最终进入.subscribe()
            }

            Disposable disposable = modelContent.subscribe(
                    chunk -> {
                        if (chunk != null && !chunk.isEmpty() && !finished.get()) {
                            hasOutput.set(true);
                            answer.append(chunk);
                            try {
                                sendEvent(emitter, "text_delta", Map.of("content", chunk));
                            } catch (Exception e) {
                                abortGeneration(emitter, assistantMessage, answer.toString(), "SSE连接中断",
                                        finished, subscription, heartbeatSubscription);
                            }
                        }
                    },
                    error -> {
                        cancelSubscription(heartbeatSubscription);
                        log.error("VIP追问生成失败: sessionId={}, messageId={}",
                                session.getSessionId(), assistantMessage.getMessageId(), error);
                        failGeneration(emitter, assistantMessage, answer.toString(),
                                modelFailureMessage(error), finished);
                    },
                    () -> {
                        cancelSubscription(heartbeatSubscription);
                        AnalysisSessionAgentTools completedTools = activeAgentTools.get();
                        completeGeneration(
                                emitter, session.getSessionId(), assistantMessage,
                                answer.toString(), conversationId, currentQuestion,
                                turnContext, completedTools, finished);
                    }
            );
            //服务端通过：.subscribe(chunk->{...},error->{...},()->{...})
            //订阅这个流。
            //三个回调含义：
            //chunk -> ...每产生一个文本片段，就执行一次。
            //error -> ...模型调用失败，执行一次。
            //() -> ...模型正常生成完毕，执行一次。

            storeSubscription(subscription, disposable, finished);//存模型流的取消句柄（disposable）
        } catch (Exception e) {
            cancelSubscription(heartbeatSubscription);
            log.error("VIP追问启动失败: sessionId={}", session.getSessionId(), e);
            failGeneration(emitter, assistantMessage, answer.toString(), "回复生成失败，请稍后重试", finished);
        }
    }



    //生成完成
    private void completeGeneration(
            SseEmitter emitter,
            String sessionId,
            AnalysisSessionMessage assistantMessage,
            String content,
            String conversationId,
            String currentQuestion,
            AnalysisSessionTurnContext turnContext,
            AnalysisSessionAgentTools agentTools,
            AtomicBoolean finished
    ) {
        if (!finished.compareAndSet(false, true)) {
            return;
        }
        try {
            if (agentTools == null) {
                throw new IllegalStateException("模型调用未创建请求级工具实例");
            }
            agentTools.requireRecommendationCompleted();
            agentTools.requireEvidenceRecorded();
            turnPersistenceService.complete(
                    sessionId, assistantMessage.getId(), content, turnContext.snapshot());
            ensureRedisMemory(conversationId, currentQuestion, content);
        } catch (Exception e) {
            log.error("VIP追问完成状态提交失败: messageId={}", assistantMessage.getMessageId(), e);
            persistFailure(assistantMessage, content);
            sendCompletionFailure(emitter, assistantMessage);
            return;
        }
        try {
            AnalysisSessionTurnSnapshot snapshot = turnContext.snapshot();
            if ("PRODUCT_RECOMMENDATION".equals(snapshot.messageType())
                    && snapshot.payloadJson() != null) {
                sendEvent(emitter, "product_recommendation", Map.of(
                        "messageId", assistantMessage.getMessageId(),
                        "payload", snapshot.payloadJson()));
            }
            sendEvent(emitter, "done", Map.of(
                    "messageId", assistantMessage.getMessageId(),
                    "state", snapshot.targetState().name()));
            emitter.complete();
        } catch (Exception e) {
            log.debug("VIP追问完成事件发送失败: messageId={}", assistantMessage.getMessageId(), e);
        }
    }

    //生成失败
    private void failGeneration(
            SseEmitter emitter,
            AnalysisSessionMessage assistantMessage,
            String partialContent,
            String publicMessage,
            AtomicBoolean finished
    ) {
        if (!finished.compareAndSet(false, true)) {
            return;
        }
        persistFailure(assistantMessage, partialContent);
        try {
            sendEvent(emitter, "error", Map.of(
                    "message", publicMessage,
                    "messageId", assistantMessage.getMessageId(),
                    "retryable", true
            ));
            emitter.complete();
        } catch (Exception e) {
            emitter.completeWithError(e);
        }
    }
//持久化失败/结束状态,并关闭
    private void abortGeneration(
            SseEmitter emitter,
            AnalysisSessionMessage assistantMessage,
            String partialContent,
            String reason,
            AtomicBoolean finished,
            AtomicReference<Disposable> modelSubscription,
            AtomicReference<Disposable> heartbeatSubscription
    ) {
        if (!finished.compareAndSet(false, true)) {
            return;
        }
        cancelSubscription(modelSubscription);
        cancelSubscription(heartbeatSubscription);
        persistFailure(assistantMessage, partialContent);
        log.info("VIP追问生成已取消: messageId={}, reason={}", assistantMessage.getMessageId(), reason);
        try {
            emitter.complete();
        } catch (Exception ignored) {
            // The connection may already be closed by the client or servlet container.
        }
    }

    private void persistFailure(AnalysisSessionMessage assistantMessage, String partialContent) {
        try {
            turnPersistenceService.fail(assistantMessage.getId(), partialContent);
        } catch (Exception e) {
            log.error("VIP追问失败状态持久化失败: messageId={}", assistantMessage.getMessageId(), e);
        }
    }

    /**
     * MessageChatMemoryAdvisor 在流式调用中通常会保存本轮上下文，但不同版本的
     * Advisor 对异常结束和自定义 subscribe 回调的时序不同。完成 MySQL 提交后做
     * 一次幂等兜底，确保 Redis 至少包含最近成功的一问一答。
     */
    private void ensureRedisMemory(String conversationId, String question, String answer) {
        if (conversationId == null || conversationId.isBlank()
                || question == null || question.isBlank()
                || answer == null || answer.isBlank()) {
            return;
        }
        try {
            List<Message> messages = analysisSessionChatMemory.get(conversationId);
            int size = messages.size();
            Message last = size == 0 ? null : messages.get(size - 1);
            Message previous = size < 2 ? null : messages.get(size - 2);

            // Advisor 已经完整写入本轮时直接返回；同时校验角色和问题，避免仅凭相同答案误判。
            if (previous != null
                    && previous.getMessageType() == MessageType.USER
                    && last != null
                    && last.getMessageType() == MessageType.ASSISTANT
                    && question.equals(previous.getText())
                    && answer.equals(last.getText())) {
                return;
            }

            // Advisor 可能只写入了用户消息，补齐助手消息即可；其它情况补写完整问答对。
            if (last == null
                    || last.getMessageType() != MessageType.USER
                    || !question.equals(last.getText())) {
                analysisSessionChatMemory.add(conversationId, new UserMessage(question));
            }
            analysisSessionChatMemory.add(conversationId, new AssistantMessage(answer));
        } catch (Exception ex) {
            // Redis 是模型短期记忆，不应覆盖 MySQL 事实源的成功提交。
            log.warn("VIP追问 Redis 短期记忆同步失败: conversationId={}", conversationId, ex);
        }
    }

    private void sendCompletionFailure(
            SseEmitter emitter,
            AnalysisSessionMessage assistantMessage
    ) {
        try {
            sendEvent(emitter, "error", Map.of(
                    "message", "回复保存失败，请使用原请求ID重试",
                    "messageId", assistantMessage.getMessageId(),
                    "retryable", true
            ));
            emitter.complete();
        } catch (Exception e) {
            emitter.completeWithError(e);
        }
    }

    //流的取消句柄的存储器 共用函数。当finished是true的时候就取消对那个流的订阅
    private void storeSubscription(
            AtomicReference<Disposable> reference,
            Disposable disposable,
            AtomicBoolean finished
    ) {
        reference.set(disposable);
        if (finished.get()) {
            cancelSubscription(reference);
        }
    }

    private void cancelSubscription(AtomicReference<Disposable> reference) {
        Disposable disposable = reference.getAndSet(null);
        if (disposable != null && !disposable.isDisposed()) {
            disposable.dispose();
        }
    }
//sse心跳发送
    private void sendHeartbeat(SseEmitter emitter) {
        try {
            synchronized (emitter) { //与sendEvent一同加锁防止心跳和文本片段并发写入
                emitter.send(SseEmitter.event().comment("heartbeat"));
            }
        } catch (Exception e) {
            throw new IllegalStateException("SSE heartbeat failed", e);
        }
    }
//判断模型失败原因返回是否值得重试
    private String modelFailureMessage(Throwable error) {
        return AnalysisSessionRetryPolicy.isTimeout(error)
                ? "回复生成超时，请重试"
                : "回复生成失败，请稍后重试";
    }

//幂等重放,助手消息生成失败时原地重试
    private SseEmitter replay(AnalysisSessionMessage assistantMessage) {
        SseEmitter emitter = new SseEmitter(sseTimeoutMillis);
        if ("COMPLETED".equals(assistantMessage.getStatus())) {
            sendEvent(emitter, "text_delta", Map.of("content", nullToEmpty(assistantMessage.getContent())));
            if ("PRODUCT_RECOMMENDATION".equals(assistantMessage.getMessageType())
                    && assistantMessage.getPayloadJson() != null) {
                sendEvent(emitter, "product_recommendation", Map.of(
                        "messageId", assistantMessage.getMessageId(),
                        "payload", assistantMessage.getPayloadJson()));
            }
            sendEvent(emitter, "done", Map.of("messageId", assistantMessage.getMessageId(), "replayed", true));
        } else if ("FAILED".equals(assistantMessage.getStatus())) {
            sendEvent(emitter, "error", Map.of(
                    "message", "上次生成失败，可以使用相同客户端请求ID重试",
                    "messageId", assistantMessage.getMessageId(),
                    "retryable", true
            ));
        } else {
            sendEvent(emitter, "status", Map.of("phase", "generating", "message", "该请求正在生成中"));
            sendEvent(emitter, "error", Map.of(
                    "message", "该请求正在生成中，请稍后刷新历史",
                    "messageId", assistantMessage.getMessageId(),
                    "retryable", false
            ));
        }
        emitter.complete();
        return emitter;
    }

    private List<AnalysisSessionMessage> latestCompletedMessages(Long sessionId, Long currentUserMessageId) {
        List<AnalysisSessionMessage> latest = messageMapper.selectLatestCompletedBefore(
                sessionId, currentUserMessageId, MAX_HISTORY_MESSAGES);
        return latest.stream()
                .sorted((left, right) -> Long.compare(left.getId(), right.getId()))
                .toList();
    }


    private void seedMemoryFromMySql(String conversationId, List<AnalysisSessionMessage> history) {
        if (conversationId == null || conversationId.isBlank()
                || history == null || history.isEmpty()) {
            return;
        }

        // 只在 Redis 没有上下文时回填，避免每次追问重复写入同一批历史消息。
        if (!analysisSessionChatMemory.get(conversationId).isEmpty()) {
            return;
        }

        for (AnalysisSessionMessage message : history) {
            if (message == null || message.getContent() == null || message.getContent().isBlank()) {
                continue;
            }
            if ("USER".equals(message.getRole())) {
                analysisSessionChatMemory.add(
                        conversationId,
                        new UserMessage(message.getContent())
                );
            } else if ("ASSISTANT".equals(message.getRole())) {
                analysisSessionChatMemory.add(
                        conversationId,
                        new AssistantMessage(message.getContent())
                );
            }
        }
    }



   //ai首次分析快照与当前会话状态（给ai看到第一句话）
    private String buildAnalysisContext(
            AnalysisSession session,
            ProductAiAnalysis analysis,
            String inheritedCategory,
            AnalysisSessionAction requestAction,
            int effectiveRoundCount
    ) {
        StringBuilder prompt = new StringBuilder();
        prompt.append("【首次分析快照】\n")
                .append("analysisId: ").append(analysis.getAnalysisId()).append('\n')
                .append("productId: ").append(analysis.getProductId()).append('\n')
                .append("当前商品类别: ").append(nullToEmpty(inheritedCategory)).append('\n')
                .append("理购值: ").append(analysis.getLigouValue()).append('\n')
                .append("理购等级: ").append(nullToEmpty(analysis.getLigouLevel())).append('\n')
                .append("分析摘要: ").append(nullToEmpty(analysis.getSummary())).append('\n')
                .append("评分与证据快照JSON: ").append(nullToEmpty(analysis.getScoreBreakdown())).append('\n')
                .append("风险JSON: ").append(nullToEmpty(analysis.getRisks())).append('\n')
                .append("替代建议JSON: ").append(nullToEmpty(analysis.getAlternatives())).append("\n\n")
                .append("【会话状态】\n")
                .append("state: ").append(session.getState()).append('\n')
                .append("persistedRoundCount: ").append(session.getRoundCount()).append('\n')
                .append("effectiveRoundCount: ").append(effectiveRoundCount).append('\n')
                .append("requestAction: ").append(requestAction == null ? "NONE" : requestAction.name()).append('\n')
                .append("recommendationContext: ").append(nullToEmpty(session.getRecommendationContext())).append("\n\n");

        return prompt.toString();
    }

    private AnalysisSessionAction parseAction(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return AnalysisSessionAction.valueOf(value.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("不支持的追问动作: " + value, ex);
        }
    }

    private String normalizeRequestContent(String content, AnalysisSessionAction action) {
        String normalized = content == null ? "" : content.trim();
        if (normalized.isEmpty() && action == AnalysisSessionAction.START_RECOMMENDATION) {
            normalized = "帮我找更合适的商品";
        }
        if (normalized.isEmpty()) {
            throw new IllegalArgumentException("消息内容不能为空");
        }
        if (normalized.length() > 200) {
            throw new IllegalArgumentException("消息内容不能超过200字");
        }
        return normalized;
    }

    private String readSystemPrompt() {
        try {
            return new String(promptResource.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalStateException("追问提示词读取失败", e);
        }
    }

    private ProductAiAnalysis requireExistingAnalysis(String analysisId) {
        if (analysisId == null || analysisId.isBlank()) {
            throw new IllegalArgumentException("分析ID不能为空");
        }
        ProductAiAnalysis analysis = analysisMapper.selectByAnalysisId(analysisId);
        if (analysis == null) {
            throw new SecurityException("分析结果不存在");
        }
        return analysis;
    }

    private AnalysisSession requireOwnedSession(Long userId, String sessionId) {
        requireLogin(userId);
        if (sessionId == null || sessionId.isBlank()) {
            throw new IllegalArgumentException("会话ID不能为空");
        }
        AnalysisSession session = sessionMapper.selectBySessionId(sessionId);
        requireSessionOwner(userId, session);
        return session;
    }

    private void requireSessionOwner(Long userId, AnalysisSession session) {
        if (session == null || !userId.equals(session.getUserId())) {
            throw new SecurityException("追问会话不存在或无权访问");
        }
    }

    private void requireLogin(Long userId) {
        if (userId == null) {
            throw new SecurityException("请先登录");
        }
    }

    private AnalysisSessionMessage newMessage(Long sessionId, String clientRequestId, String role, String status) {
        AnalysisSessionMessage message = new AnalysisSessionMessage();
        message.setMessageId(newBusinessId("am_"));
        message.setAnalysisSessionId(sessionId);
        message.setClientRequestId(clientRequestId);
        message.setRole(role);
        message.setMessageType("TEXT");
        message.setPayloadJson(null);
        message.setUsedEvidenceIds(null);
        message.setToolSummary(null);
        message.setStatus(status);
        return message;
    }

    private AnalysisSessionVO toSessionVO(AnalysisSession session, VipPermissionVO permission) {
        int count = session.getUserMessageCount() == null ? 0 : session.getUserMessageCount();
        int status = session.getStatus() == null ? 0 : session.getStatus();
        boolean canSend = permission.allowed() && status == 1 && count < MAX_USER_MESSAGES;
        return new AnalysisSessionVO(
                session.getSessionId(), session.getAnalysisId(), session.getState(), count, status,
                canSend, permission.allowed(), permission.reason(), session.getLastActiveAt()
        );
    }

    private AnalysisSessionMessageVO toMessageVO(AnalysisSessionMessage message) {
        return new AnalysisSessionMessageVO(
                message.getId(), message.getMessageId(), message.getRole(), message.getMessageType(),
                message.getContent(), message.getPayloadJson(), message.getUsedEvidenceIds(),
                message.getStatus(), message.getCreatedAt()
        );
    }

    private void sendEvent(SseEmitter emitter, String name, Map<String, ?> data) {
        try {
            synchronized (emitter) {
                emitter.send(SseEmitter.event().name(name).data(data, MediaType.APPLICATION_JSON));
            }
        } catch (Exception e) {
            throw new IllegalStateException("SSE连接写入失败", e);
        }
    }

    private String newBusinessId(String prefix) {
        return prefix + UUID.randomUUID().toString().replace("-", "");
    }

    private String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
