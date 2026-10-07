package com.leego.service;

import com.leego.entity.Product;
import com.leego.entity.ProductKeywordHit;

import java.util.List;

public interface EsService {
    List<ProductKeywordHit> query(String keyword, int limit);

    void syncProducts(List<Product> products);

    void ensureIndexAndSync(List<Product> products);
}
