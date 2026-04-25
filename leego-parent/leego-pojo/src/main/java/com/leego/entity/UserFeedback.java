package com.leego.entity;

import lombok.Builder;
import lombok.Data;
import java.io.Serializable;
import java.time.LocalDateTime;

@Data
@Builder
public class UserFeedback implements Serializable {
    
    /** 主键ID */
    private Long id;
    
    /** 用户ID */
    private Long userId;
    
    /** 商品ID */
    private Long productId;
    
    /** 反馈类型: 1误判智商税, 2漏报智商税, 3价格错误, 4推荐不相关 */
    private Integer feedbackType;
    
    /** 反馈内容 */
    private String content;
    
    /** 处理状态: 0待审核, 1已采纳, 2已拒绝 */
    private Integer status;
    
    /** 创建时间 */
    private LocalDateTime createdAt;
}
