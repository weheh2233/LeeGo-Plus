package com.leego.entity;

import lombok.Data;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
public class PriceHistory implements Serializable {
    
    /** 主键ID */
    private Long id;
    
    /** 关联商品ID */
    private Long productId;
    
    /** 关联平台ID */
    private Integer platformId;
    
    /** 价格日期 */
    private LocalDate priceDate;
    
    /** 当日价格 */
    private BigDecimal price;
    
    /** 记录入库时间 */
    private LocalDateTime createdAt;
}
