package com.leego.entity;

import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * VIP 商品分析追问会话实体。
 *
 * <p>一条会话绑定一次首次商品分析，保存推荐流程状态、结构化条件快照和轮次等
 * 需要长期保留的业务事实；短期对话窗口由 Redis ChatMemory 辅助保存。</p>
 */
@Data
public class AnalysisSession implements Serializable {

    /** 数据库自增主键。 */
    private Long id;
    /** 对外暴露的会话唯一标识，通常为 UUID。 */
    private String sessionId;
    /** 关联的首次商品分析任务 ID。 */
    private String analysisId;
    /** 会话所属用户 ID。 */
    private Long userId;
    /** 会话状态，对应 AnalysisSessionState 的数据库字符串值。 */
    private String state;
    /** 版本化 RecommendationContext JSON，保存长期推荐条件快照。 */
    private String recommendationContext;
    /** 已成功提交的关键补问轮次，不是助手消息总数。 */
    private Integer roundCount;
    /** 本会话已接收并持久化的用户消息数量。 */
    private Integer userMessageCount;
    /** 会话生命周期状态：0-只读或关闭，1-正常。 */
    private Integer status;
    /** 最近一次成功处理会话操作的时间。 */
    private LocalDateTime lastActiveAt;
    /** 会话创建时间。 */
    private LocalDateTime createdAt;
    /** 会话记录最近更新时间。 */
    private LocalDateTime updatedAt;
}
