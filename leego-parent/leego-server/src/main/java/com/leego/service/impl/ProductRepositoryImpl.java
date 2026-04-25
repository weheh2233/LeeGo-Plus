package com.leego.service.impl;

import com.leego.mapper.ProductMapper;
import com.leego.service.ProductRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

@Component
public class ProductRepositoryImpl implements ProductRepository {
    
    @Autowired
    private ProductMapper productMapper;

    @Override
    public List<Map<String, Object>> findAllProductsForVectorization() {
        return productMapper.selectAllWithPrice();
    }
}
