package com.leego.entity;

import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * VIP 追问会话消息实体。
 *
 * <p>消息事实以 MySQL 为准。模型流期间助手消息先处于 GENERATING，成功、失败或
 * 断线收尾后再更新为最终状态；内容之外的结构化卡片、证据和工具审计信息分别保存
 * 在扩展字段中。</p>
 */
@Data
public class AnalysisSessionMessage implements Serializable {

    /** 数据库自增主键，用于游标分页和消息顺序。 */
    private Long id;
    /** 对外暴露的消息唯一标识，通常为 UUID。 */
    private String messageId;
    /** 关联的 analysis_session 主键。 */
    private Long analysisSessionId;
    /** 客户端请求幂等键，用于重试和断线重连去重。 */
    private String clientRequestId;
    /** 消息角色：USER、ASSISTANT 或 SYSTEM。 */
    private String role;
    /** 消息类型，例如 TEXT 或 PRODUCT_RECOMMENDATION。 */
    private String messageType;
    /** 最终展示给用户的文本内容。 */
    private String content;
    /** 结构化扩展信息 JSON，例如响应元数据或推荐卡片载荷。 */
    private String payloadJson;
    /** 本轮最终采用的证据 ID 列表，按现有存储格式保存。 */
    private String usedEvidenceIds;
    /** 工具调用摘要及审计信息。 */
    private String toolSummary;
    /** 消息生成状态：GENERATING、COMPLETED 或 FAILED。 */
    private String status;
    /** 消息创建时间。 */
    private LocalDateTime createdAt;
    /** 消息最近更新时间。 */
    private LocalDateTime updatedAt;
}
