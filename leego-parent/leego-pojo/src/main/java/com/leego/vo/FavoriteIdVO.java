package com.leego.vo;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 收藏响应VO（通用）
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FavoriteIdVO implements Serializable {

    /** 收藏记录ID */
    private Long favoriteId;

    /** 用户ID */
    private String userId;

    /** 商品ID */
    private Long productId;

    /** 商品名称 */
    private String productName;

    /** 商品图片URL */
    private String mainImage;

    /** 收藏时间 */
    private LocalDateTime favoritedAt;
}
