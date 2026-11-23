package com.leego.service;

import com.leego.entity.Product;

import java.util.List;

/** 商品增删改查。 */
public interface ProductService {

    List<Product> list();

    Product getById(Long id);

    Product create(Product product);

    Product update(Long id, Product product);

    void delete(Long id);
}
