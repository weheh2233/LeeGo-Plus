package com.leego.entity;

import lombok.Data;
import java.io.Serializable;
import java.time.LocalDateTime;

@Data
public class UserFavorite implements Serializable {
    
    /** 用户ID */
    private Long userId;
    
    /** 商品ID */
    private Long productId;
    
    /** 创建时间 */
    private LocalDateTime createdAt;
}
