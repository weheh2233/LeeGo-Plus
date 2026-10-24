package com.leego.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.leego.analysis.session.state.AnalysisSessionState;
import com.leego.analysis.session.state.AnalysisSessionTurnSnapshot;
import com.leego.analysis.session.recommendation.RecommendationContext;
import com.leego.analysis.session.recommendation.RecommendationContextCodec;
import com.leego.entity.AnalysisSession;
import com.leego.entity.AnalysisSessionMessage;
import com.leego.mapper.AnalysisSessionMapper;
import com.leego.mapper.AnalysisSessionMessageMapper;
import com.leego.mapper.UserSearchRecordMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;

@Slf4j
@Service
public class AnalysisSessionTurnPersistenceService {

    private final AnalysisSessionMapper sessionMapper;
    private final AnalysisSessionMessageMapper messageMapper;
    private final UserSearchRecordMapper searchRecordMapper;
    private final RecommendationContextCodec contextCodec;
    private final ObjectMapper objectMapper;

    public AnalysisSessionTurnPersistenceService(
            AnalysisSessionMapper sessionMapper,
            AnalysisSessionMessageMapper messageMapper,
            UserSearchRecordMapper searchRecordMapper,
            RecommendationContextCodec contextCodec,
            ObjectMapper objectMapper
    ) {
        this.sessionMapper = sessionMapper;
        this.messageMapper = messageMapper;
        this.searchRecordMapper = searchRecordMapper;
        this.contextCodec = contextCodec;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public void complete(
            String sessionId,
            Long assistantMessageId,
            String content,
            AnalysisSessionTurnSnapshot snapshot
    ) {
        if (snapshot == null) {
            throw new IllegalArgumentException("单轮提交快照不能为空");
        }
        validateSnapshot(snapshot);
        AnalysisSession session = sessionMapper.selectBySessionIdForUpdate(sessionId);
        if (session == null) {
            throw new IllegalStateException("追问会话不存在");
        }
        AnalysisSessionMessage message = requireLockedAssistantMessage(assistantMessageId, session.getId());
        if ("COMPLETED".equals(message.getStatus())) {
            return;
        }
        if (!"GENERATING".equals(message.getStatus())) {
            throw new IllegalStateException("助手消息不处于生成中状态");
        }

        requireUnchangedSession(session, snapshot);
        if (snapshot.sessionUpdateRequired()) {
            if (sessionMapper.updateRecommendationState(
                    session.getId(),
                    snapshot.targetState().name(),
                    contextCodec.write(snapshot.targetRecommendationContext()),
                    snapshot.targetRoundCount()) != 1) {
                throw new IllegalStateException("追问会话状态提交失败");
            }
        }

        message.setContent(content == null ? "" : content);
        message.setMessageType(snapshot.messageType());
        message.setPayloadJson(snapshot.payloadJson());
        message.setUsedEvidenceIds(writeJson(snapshot.usedEvidenceIds()));
        message.setToolSummary(writeJson(snapshot.toolSummaryEvents()));
        message.setStatus("COMPLETED");
        if (messageMapper.completeGeneratingResult(message) != 1) {
            throw new IllegalStateException("助手消息完成状态提交失败");
        }
        touchSearchHistory(session);
    }

    @Transactional
    public void fail(Long assistantMessageId, String partialContent) {
        AnalysisSessionMessage message = messageMapper.selectByIdForUpdate(assistantMessageId);
        if (message == null) {
            throw new IllegalStateException("助手消息不存在");
        }
        if ("FAILED".equals(message.getStatus()) || "COMPLETED".equals(message.getStatus())) {
            return;
        }
        if (!"ASSISTANT".equals(message.getRole()) || !"GENERATING".equals(message.getStatus())) {
            throw new IllegalStateException("助手消息不处于生成中状态");
        }
        message.setContent(partialContent == null ? "" : partialContent);
        message.setMessageType("ERROR");
        message.setStatus("FAILED");
        if (messageMapper.failGeneratingResult(message) != 1) {
            throw new IllegalStateException("助手消息失败状态提交失败");
        }
    }

    private AnalysisSessionMessage requireLockedAssistantMessage(Long messageId, Long analysisSessionId) {
        AnalysisSessionMessage message = messageMapper.selectByIdForUpdate(messageId);
        if (message == null
                || !Objects.equals(analysisSessionId, message.getAnalysisSessionId())
                || !"ASSISTANT".equals(message.getRole())) {
            throw new IllegalStateException("助手消息不存在或不属于当前会话");
        }
        return message;
    }

    private void requireUnchangedSession(
            AnalysisSession current,
            AnalysisSessionTurnSnapshot snapshot
    ) {
        AnalysisSessionState currentState = AnalysisSessionState.fromDatabaseValue(current.getState());
        int currentRoundCount = current.getRoundCount() == null ? 0 : current.getRoundCount();

        RecommendationContext currentContext = contextCodec.read(current.getRecommendationContext());

        if (currentState != snapshot.expectedState()
                || currentRoundCount != snapshot.expectedRoundCount()
                || !currentContext.equals(snapshot.expectedRecommendationContext())) {
            throw new IllegalStateException("追问会话状态已变化，拒绝提交过期模型结果");
        }
    }

    private void validateSnapshot(AnalysisSessionTurnSnapshot snapshot) {
        if (snapshot.expectedState() == null
                || snapshot.targetState() == null
                || snapshot.expectedRecommendationContext() == null
                || snapshot.targetRecommendationContext() == null) {
            throw new IllegalArgumentException("单轮提交快照缺少会话状态或推荐上下文");
        }
        if (snapshot.expectedRoundCount() < 0 || snapshot.expectedRoundCount() > 3
                || snapshot.targetRoundCount() < 0 || snapshot.targetRoundCount() > 3
                || snapshot.effectiveRoundCount() < snapshot.expectedRoundCount()
                || snapshot.effectiveRoundCount() > snapshot.expectedRoundCount() + 1
                || snapshot.effectiveRoundCount() > 3) {
            throw new IllegalArgumentException("单轮提交快照的补问轮次不合法");
        }
        if (!"TEXT".equals(snapshot.messageType())
                && !"PRODUCT_RECOMMENDATION".equals(snapshot.messageType())) {
            throw new IllegalArgumentException("单轮提交快照的消息类型不合法");
        }
        if (snapshot.usedEvidenceIds() == null || snapshot.toolSummaryEvents() == null) {
            throw new IllegalArgumentException("单轮提交快照缺少证据或工具审计信息");
        }
        boolean actualSessionUpdate = snapshot.expectedState() != snapshot.targetState()
                || snapshot.expectedRoundCount() != snapshot.targetRoundCount()
                || !snapshot.expectedRecommendationContext().equals(snapshot.targetRecommendationContext());
        if (actualSessionUpdate != snapshot.sessionUpdateRequired()) {
            throw new IllegalArgumentException("单轮提交快照的会话更新标记不一致");
        }
    }

    private String writeJson(List<String> values) {
        try {
            return objectMapper.writeValueAsString(values == null ? List.of() : values);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("追问证据或工具审计信息无法序列化", ex);
        }
    }

    private void touchSearchHistory(AnalysisSession session) {
        if (session.getAnalysisId() == null || session.getAnalysisId().isBlank()
                || session.getUserId() == null) {
            return;
        }
        try {
            int rows = searchRecordMapper.touchLastActiveByAnalysisIdAndUserId(
                    session.getAnalysisId(), session.getUserId());
            if (rows == 0) {
                log.debug("追问完成后未找到可刷新的搜索历史: analysisId={}, userId={}",
                        session.getAnalysisId(), session.getUserId());
            }
        } catch (Exception ex) {
            log.warn("追问完成后刷新搜索历史活跃时间失败: analysisId={}, userId={}",
                    session.getAnalysisId(), session.getUserId(), ex);
        }
    }
}
