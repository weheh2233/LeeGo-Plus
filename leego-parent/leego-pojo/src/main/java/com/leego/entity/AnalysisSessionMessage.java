package com.leego.entity;

import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

@Data
public class AnalysisSessionMessage implements Serializable {

    private Long id;
    /** 消息唯一标识 (UUID) */
    private String messageId;
    /** 关联的会话ID (analysis_session 表主键) */
    private Long analysisSessionId;
    /** 客户端请求ID (用于幂等性) */
    private String clientRequestId;
    /** 角色: user/assistant/system */
    private String role;
    /** 消息类型: text/tool_call/tool_result/error */
    private String messageType;
    /** 消息内容 */
    private String content;
    /** 扩展信息 (JSON, 如工具调用参数/结果) */
    private String payloadJson;
    /** 引用的证据ID列表 (逗号分隔) */
    private String usedEvidenceIds;
    /** 工具调用摘要 */
    private String toolSummary;
    /** 消息状态: pending/completed/failed */
    private String status;
    /** 创建时间 */
    private LocalDateTime createdAt;
    /** 更新时间 */
    private LocalDateTime updatedAt;
}
