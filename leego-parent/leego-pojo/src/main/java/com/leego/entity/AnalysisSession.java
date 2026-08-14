package com.leego.entity;

import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

@Data
public class AnalysisSession implements Serializable {

    private Long id;
    /** 会话唯一标识 (UUID) */
    private String sessionId;
    /** 关联的分析任务ID (来自 product_ai_analysis 表) */
    private String analysisId;
    /** 用户ID */
    private Long userId;
    /** 会话状态: 当前对话状态（默认是analysis_qa，会切换到）*/
    private String state;
    /** AI推荐的上下文信息 (JSON) */
    private String recommendationContext;
    /** 对话轮次 (AI回复次数) */
    private Integer roundCount;
    /** 用户消息数 */
    private Integer userMessageCount;
    /** 状态: 0-只读/关闭 1-正常 */
    private Integer status;
    /** 最后活跃时间 */
    private LocalDateTime lastActiveAt;
    /** 创建时间 */
    private LocalDateTime createdAt;
    /** 更新时间 */
    private LocalDateTime updatedAt;
}
