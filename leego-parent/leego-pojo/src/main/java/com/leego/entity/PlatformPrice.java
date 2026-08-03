package com.leego.entity;

import lombok.Data;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
public class PlatformPrice implements Serializable {
    
    /** 主键ID */
    private Long id;
    
    /** 关联商品ID */
    private Long productId;
    
    /** 关联平台ID */
    private Integer platformId;

    /** 店铺名称 */
    private String shopName;

    /** 当前售价 */
    private BigDecimal price;
    
    /** 原价/划线价 */
    private BigDecimal originalPrice;
    
    /** 销量 */
    private Integer sales;
    
    /** 商品详情页链接 */
    private String productUrl;
    
    /** 优惠券信息(JSON) */
    private String couponInfo;
    
    /** 是否在售: 0下架, 1在售 */
    private Integer isAvailable;
    
    /** 更新时间 */
    private LocalDateTime updatedAt;
}
