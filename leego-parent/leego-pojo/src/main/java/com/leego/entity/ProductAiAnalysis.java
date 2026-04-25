package com.leego.entity;



import lombok.Data;
import java.io.Serializable;
import java.time.LocalDateTime;

@Data
public class ProductAiAnalysis implements Serializable {
    
    /** 主键ID */
    private Long id;
    
    /** 商品ID（逻辑外键） */
    private Long productId;
    
    /** 用户问题 */
    private String question;
    
    /** AI分析结果JSON */
    private String result;
    
    /** 创建时间 */
    private LocalDateTime createdAt;
    
    /** 更新时间 */
    private LocalDateTime updatedAt;
}
