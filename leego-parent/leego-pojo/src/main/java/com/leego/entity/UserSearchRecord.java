package com.leego.entity;

import lombok.Data;
import java.io.Serializable;
import java.time.LocalDateTime;

@Data
public class UserSearchRecord implements Serializable {
    
    /** 主键ID */
    private Long id;
    
    /** 用户ID */
    private Long userId;
    
    /** 搜索关键词 */
    private String keyword;
    
    /** 返回的商品ID列表(JSON) */
    private String resultProductIds;
    
    /** 创建时间 */
    private LocalDateTime createdAt;
}
