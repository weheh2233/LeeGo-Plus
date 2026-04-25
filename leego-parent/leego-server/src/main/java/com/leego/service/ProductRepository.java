package com.leego.service;

import java.util.List;
import java.util.Map;

public interface ProductRepository {
    List<Map<String, Object>> findAllProductsForVectorization();
}
