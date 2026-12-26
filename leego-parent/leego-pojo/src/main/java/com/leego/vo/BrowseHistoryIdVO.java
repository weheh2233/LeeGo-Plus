package com.leego.vo;


import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 浏览历史（搜索记录）响应VO
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BrowseHistoryIdVO implements Serializable {

    /** 搜索记录ID */
    private Long id;

    /** 用户ID */
    private String userId;

    /** 搜索关键词 */
    private String msg;

    /** 原始搜索会话ID，用于恢复原搜索结果上下文 */
    private String queryId;

    /** 搜索结果的商品ID列表（JSON字符串） */
    private String resultProductIds;

    /** 该搜索上下文下最近一次深度分析的商品ID；没有分析过时为空 */
    private Long lastAnalyzedProductId;

    /** 该搜索下最近一次分析的快照 ID */
    private String lastAnalysisId;

    /** 本次搜索使用的预算；恢复搜索结果时必须一并带回 */
    private Double budget;

    /** 历史列表展示时间，优先使用最近活跃时间 */
    private LocalDateTime viewedAt;
}
