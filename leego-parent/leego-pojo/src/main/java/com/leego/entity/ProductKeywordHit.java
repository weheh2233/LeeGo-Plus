package com.leego.entity;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class ProductKeywordHit {
    private Long productId;
    private Double relevance;
}

//新增一个很小的查询结果对象，比如：
//public class ProductKeywordHit {
//    private Long productId;
//    private Double relevance;
//}



//这个是用于作为一个很小的查询返回实体，一个是商品id，另一个相关系数,关键词索引通过