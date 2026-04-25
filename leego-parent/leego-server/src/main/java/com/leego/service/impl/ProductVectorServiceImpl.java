package com.leego.service.impl;//package com.leego.service.impl;
//
//import com.leego.mapper.ProductMapper;
//import lombok.extern.slf4j.Slf4j;
//import org.springframework.ai.document.Document;
//import org.springframework.ai.vectorstore.VectorStore;
//import org.springframework.beans.factory.annotation.Autowired;
//import org.springframework.stereotype.Service;
//
//import jakarta.annotation.PostConstruct;
//import java.util.*;
//import java.util.stream.Collectors;
//
//@Slf4j
//@Service
//public class ProductVectorServiceImpl {
//
//    @Autowired
//    private ProductMapper productMapper;
//
//    @Autowired
//    private VectorStore vectorStore;
//
//
//
//    @PostConstruct
//    public void initVectorDatabase() {
//        try {
//            log.info("开始初始化商品向量数据库...");
//
//            List<Map<String, Object>> flatProductList = productMapper.selectAllWithPrice();
//            if (flatProductList.isEmpty()) {
//                log.warn("没有商品数据，跳过向量化");
//                return;
//            }
//
//            Map<Long, Map<String, Object>> groupedProducts = groupProductsById(flatProductList);
//
//            List<String> idsToDelete = groupedProducts.keySet().stream()
//                    .map(id -> "product:" + id)
//                    .collect(Collectors.toList());
//            if (!idsToDelete.isEmpty()) {
//                try {
//                    vectorStore.delete(idsToDelete);
//                    log.info("已删除旧版本文档，ID数量: {}", idsToDelete.size());
//                } catch (Exception e) {
//                    log.warn("删除旧文档时出现异常: {}", e.getMessage());
//                }
//            }
//
//            List<Document> documents = groupedProducts.entrySet().stream()
//                    .map(entry -> convertToDocument(entry.getKey(), entry.getValue()))
//                    .collect(Collectors.toList());
//
//            int batchSize = 10;
//            for (int i = 0; i < documents.size(); i += batchSize) {
//                int end = Math.min(i + batchSize, documents.size());
//                List<Document> batch = documents.subList(i, end);
//                vectorStore.add(batch);
//                log.info("已向量化批次: {}/{}", end, documents.size());
//            }
//
//            log.info("商品向量数据库初始化完成: 文档数={}", documents.size());
//
//        } catch (Exception e) {
//            log.error("向量数据库初始化失败: {}", e.getMessage(), e);
//        }
//    }
//
//    private Map<Long, Map<String, Object>> groupProductsById(List<Map<String, Object>> flatList) {
//        Map<Long, Map<String, Object>> productMap = new LinkedHashMap<>();
//
//        for (Map<String, Object> row : flatList) {
//            Long productId = ((Number) row.get("id")).longValue();
//
//            if (!productMap.containsKey(productId)) {
//                Map<String, Object> product = new HashMap<>();
//                product.put("productId", productId);
//                product.put("name", row.get("name"));
//                product.put("brand", row.get("brand"));
//                product.put("category", row.get("category"));
//                product.put("subCategory", row.get("sub_category"));
//                product.put("mainImage", row.get("main_image"));
//                product.put("description", row.get("description"));
//                product.put("platforms", new ArrayList<Map<String, Object>>());
//                productMap.put(productId, product);
//            }
//
//            Map<String, Object> product = productMap.get(productId);
//            List<Map<String, Object>> platforms = (List<Map<String, Object>>) product.get("platforms");
//
//            if (row.get("platform_id") != null) {
//                Map<String, Object> platform = new HashMap<>();
//                platform.put("platformId", row.get("platform_id"));
//                platform.put("platformName", row.get("platform_name"));
//                platform.put("shopName", row.get("shop_name"));
//
//                Object priceObj = row.get("price");
//                if (priceObj != null) {
//                    platform.put("price", ((Number) priceObj).doubleValue());
//                }
//
//                Object originalPriceObj = row.get("original_price");
//                if (originalPriceObj != null) {
//                    platform.put("originalPrice", ((Number) originalPriceObj).doubleValue());
//                }
//
//                Object salesObj = row.get("sales");
//                if (salesObj != null) {
//                    platform.put("sales", ((Number) salesObj).intValue());
//                }
//
//                platforms.add(platform);
//            }
//        }
//
//        return productMap;
//    }
//
//    private Document convertToDocument(Long productId, Map<String, Object> productData) {
//        String name = (String) productData.get("name");
//        String brand = (String) productData.get("brand");
//        String category = (String) productData.get("category");
//        String subCategory = (String) productData.get("subCategory");
//        String description = (String) productData.get("description");
//
//        List<Map<String, Object>> platforms = (List<Map<String, Object>>) productData.get("platforms");
//
//        StringBuilder contentBuilder = new StringBuilder();
//        contentBuilder.append("商品: ").append(name != null ? name : "").append("\n");
//        contentBuilder.append("品牌: ").append(brand != null ? brand : "未知").append("\n");
//        contentBuilder.append("分类: ").append(category != null ? category : "未分类");
//        if (subCategory != null && !subCategory.isEmpty()) {
//            contentBuilder.append("/").append(subCategory);
//        }
//        contentBuilder.append("\n");
//
//        if (description != null && !description.isEmpty()) {
//            contentBuilder.append("描述: ").append(description).append("\n");
//        }
//
//        contentBuilder.append("价格和店铺信息:\n");
//        for (Map<String, Object> platform : platforms) {
//            String platformName = (String) platform.get("platformName");
//            String shopName = (String) platform.get("shopName");
//            Double price = (Double) platform.get("price");
//
//            if (platformName != null && price != null) {
//                contentBuilder.append("- ");
//                contentBuilder.append(platformName).append(" ");
//                if (shopName != null) {
//                    contentBuilder.append(shopName).append(" ");
//                }
//                contentBuilder.append(String.format("价格:%.2f元", price));
//
//                Double originalPrice = (Double) platform.get("originalPrice");
//                if (originalPrice != null && originalPrice > price) {
//                    contentBuilder.append(String.format(" 原价:%.2f元", originalPrice));
//                }
//
//                Integer sales = (Integer) platform.get("sales");
//                if (sales != null && sales > 0) {
//                    contentBuilder.append(String.format(" 销量:%d", sales));
//                }
//
//                contentBuilder.append("\n");
//            }
//        }
//
//        String content = contentBuilder.toString().trim();
//
//        Map<String, Object> metadata = new HashMap<>();
//        metadata.put("productId", productId);
//        metadata.put("name", name != null ? name : "");
//        metadata.put("brand", brand != null ? brand : "未知品牌");
//        metadata.put("category", category != null ? category : "未分类");
//        metadata.put("subCategory", subCategory != null ? subCategory : "");
//        metadata.put("mainImage", productData.get("mainImage") != null ? productData.get("mainImage") : "");
//        metadata.put("description", description != null ? description : "");
//
//        if (!platforms.isEmpty()) {
//            Map<String, Object> firstPlatform = platforms.get(0);
//            metadata.put("platformId", firstPlatform.get("platformId") != null ? firstPlatform.get("platformId") : 0);
//            metadata.put("platformName", firstPlatform.get("platformName") != null ? firstPlatform.get("platformName") : "");
//            metadata.put("shopName", firstPlatform.get("shopName") != null ? firstPlatform.get("shopName") : "");
//            metadata.put("price", firstPlatform.get("price"));
//            if (firstPlatform.get("originalPrice") != null) {
//                metadata.put("originalPrice", firstPlatform.get("originalPrice"));
//            }
//            if (firstPlatform.get("sales") != null) {
//                metadata.put("sales", firstPlatform.get("sales"));
//            }
//        }
//
//        String docId = "product:" + productId;
//
//        return Document.builder()
//                .id(docId)
//                .text(content)
//                .metadata(metadata)
//                .build();
//
//    }
//}
