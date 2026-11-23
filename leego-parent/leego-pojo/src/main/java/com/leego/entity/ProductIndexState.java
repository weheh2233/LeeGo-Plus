package com.leego.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 商品向量索引状态表
 * 用于跟踪商品语义内容的向量化状态，支持幂等同步和增量更新
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProductIndexState implements Serializable {

    /** 商品ID（主键） */
    private Long productId;

    /** 语义内容哈希（用于检测商品内容变化） */
    private String contentHash;

    /** 索引版本 */
    private String indexVersion;

    /** Embedding模型 */
    private String embeddingModel;

    /** 索引时间 */
    private LocalDateTime indexedAt;

    /** 状态: 0失败, 1成功 */
    private Integer status;

    /** 错误信息（失败时记录） */
    private String errorMessage;
}
