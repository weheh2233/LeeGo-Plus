package com.leego.mapper;

import lombok.Data;

/** A product's currently available platform prices, used by search ranking. */
@Data
public class ProductPriceStats {
    private Long productId;
    private Double minPrice;
    private Integer availableCount;
}
