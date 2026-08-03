package com.leego.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 用户收藏实体
 * 存储用户收藏商品时的快照信息
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserFavorite implements Serializable {

    /** 收藏记录ID */
    private Long id;

    /** 用户ID */
    private Long userId;

    /** 商品ID */
    private Long productId;

    /** 商品名称快照 */
    private String productName;

    /** 商品图片快照 */
    private String productImage;

    /** 最低价格快照 */
    private BigDecimal productPrice;

    /** 各平台价格快照（JSON字符串） */
    private String productPlatforms;

    /** 收藏时间 */
    private LocalDateTime createdAt;
}
