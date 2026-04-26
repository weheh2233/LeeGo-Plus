package com.leego.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserFavorite implements Serializable {

    private Long id;

    private Long userId;

    private Long productId;

    private String productName;

    private String productImage;

    private BigDecimal productPrice;

    /** 商品在各平台的价格信息列表（JSON存储） */
    private List<PlatformPriceInfo> productPlatforms;

    private LocalDateTime createdAt;

    /**
     * 内部类：平台价格信息
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PlatformPriceInfo implements Serializable {
        private String platform;   // 电商平台
        private String shopName;   // 店铺名称
        private BigDecimal price;  // 商品价格
    }
}
