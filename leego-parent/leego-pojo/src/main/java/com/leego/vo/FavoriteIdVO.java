package com.leego.vo;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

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

    /** 商品价格（最低价格） */
    private BigDecimal productPrice;

    /** 商品在各平台的价格信息列表 */
    private List<PlatformPriceVO> productPlatforms;

    /** 收藏时间 */
    private LocalDateTime favoritedAt;

    /**
     * 内部类：平台价格信息VO
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PlatformPriceVO implements Serializable {
        private String platform;   // 电商平台
        private String shopName;   // 店铺名称
        private BigDecimal price;  // 商品价格
    }
}
