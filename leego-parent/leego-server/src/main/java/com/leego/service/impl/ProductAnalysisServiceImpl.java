package com.leego.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.leego.dto.ProductAnalyzeRequest;
import com.leego.records.ProductAnalyzeVO;
import com.leego.service.ProductAnalysisService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * AI深度决策分析服务实现类
 */
@Slf4j
@Service
public class ProductAnalysisServiceImpl implements ProductAnalysisService {
    
    @Value("classpath:AI_prompts/product-analysis-prompt.txt")
    private Resource promptTemplateResource;
    
    private final ChatClient qwen3ChatClient;
    private final ObjectMapper objectMapper;
    private final RedisTemplate<String, Object> redisTemplate;
    
    // ⚠️ 缓存相关常量
    private static final String ANALYSIS_CACHE_KEY_PREFIX = "product:analysis:";
    // 缓存TTL：24小时（商品分析结果相对稳定，可以缓存更长时间）
    private static final long ANALYSIS_CACHE_TTL_MINUTES = 24 * 60;  // 24小时 = 1440分钟
    
    public ProductAnalysisServiceImpl(
            @Qualifier("qwenChatClient") ChatClient qwenChatClient,
            ObjectMapper objectMapper,
            RedisTemplate<String, Object> redisTemplate) {
        this.qwen3ChatClient = qwenChatClient;
        this.objectMapper = objectMapper;
        this.redisTemplate = redisTemplate;
    }
    
    @Override
    public List<ProductAnalyzeVO> analyzeProductsSync(ProductAnalyzeRequest request) {
        long startTime = System.currentTimeMillis();
        
        try {
            // 步骤1：生成缓存key并检查缓存
            String cacheKey = generateAnalysisCacheKey(request);
            
            List<ProductAnalyzeVO> cachedResult = getCachedAnalysisResult(cacheKey);
            if (cachedResult != null) {
                log.info("✅ 命中商品分析缓存: key={}, 商品数={}", cacheKey, cachedResult.size());
                long endTime = System.currentTimeMillis();
                log.info("⏱️ analyzeProductsSync方法执行时间(缓存): {} ms", (endTime - startTime));
                return cachedResult;
            }
            
            log.info("❌ 未命中缓存，执行AI深度分析: key={}", cacheKey);
            
            log.info("开始AI深度决策分析(非流式): userId={}, 商品数量={}", 
                    request.getUserId(), request.getList().size());
            
            // 步骤2：构建商品信息文本
            String productListText = buildProductListText(request.getList());
            
            // 步骤3：构建AI提示词
            Prompt prompt = buildPrompt(request, productListText);
            
            // 步骤4：调用AI模型进行分析
            String aiResponse = qwen3ChatClient.prompt(prompt)
                    .call()
                    .content();
            
            // 步骤5：解析AI响应
            List<ProductAnalyzeVO> results = parseAIResponse(aiResponse);
            
            // 步骤6：缓存分析结果
            cacheAnalysisResult(cacheKey, results);
            
            long endTime = System.currentTimeMillis();
            log.info("✅ AI深度决策分析完成，耗时: {} ms, 分析商品数: {}", 
                    (endTime - startTime), results.size());
            
            return results;
            
        } catch (Exception e) {
            long endTime = System.currentTimeMillis();
            log.error("❌ AI深度决策分析失败，耗时: {} ms, 错误: {}", 
                    (endTime - startTime), e.getMessage(), e);
            throw new RuntimeException("AI分析服务调用失败，请稍后再试", e);
        }
    }
    
    @Override
    public Flux<ServerSentEvent<String>> analyzeProducts(ProductAnalyzeRequest request) {
        try {
            log.info("开始AI深度决策分析(流式): userId={}, 商品数量={}", 
                    request.getUserId(), request.getList().size());
            
            // 构建商品信息文本
            String productListText = buildProductListText(request.getList());
            
            // 构建AI提示词
            Prompt prompt = buildPrompt(request, productListText);
            
            // 流式调用AI模型
            Flux<String> streamFlux = qwen3ChatClient.prompt(prompt)
                    .stream()
                    .content();
            
            return streamFlux
                    .map(chunk -> ServerSentEvent.<String>builder()
                            .data(chunk)
                            .build());
            
        } catch (Exception e) {
            log.error("AI流式分析失败: {}", e.getMessage(), e);
            return Flux.error(new RuntimeException("AI分析服务返回数据失败", e));
        }
    }
    
    /**
     * 构建商品列表文本
     */
    private String buildProductListText(List<ProductAnalyzeRequest.ProductItem> products) {
        StringBuilder sb = new StringBuilder();
        
        for (int i = 0; i < products.size(); i++) {
            ProductAnalyzeRequest.ProductItem product = products.get(i);
            sb.append("【商品 ").append(i + 1).append("】\n");
            sb.append("商品名称: ").append(product.getName()).append("\n");
            
            if (product.getPlatforms() != null && !product.getPlatforms().isEmpty()) {
                sb.append("平台信息:\n");
                for (ProductAnalyzeRequest.PlatformInfo platform : product.getPlatforms()) {
                    sb.append("  - 平台: ").append(platform.getPlatform());
                    if (platform.getShopName() != null) {
                        sb.append(", 店铺: ").append(platform.getShopName());
                    }
                    if (platform.getPrice() != null) {
                        sb.append(", 价格: ").append(platform.getPrice()).append("元");
                    }
                    sb.append("\n");
                }
            }
            sb.append("\n");
        }
        
        return sb.toString();
    }
    
    /**
     * 构建AI提示词
     */
    private Prompt buildPrompt(ProductAnalyzeRequest request, String productListText) {
        try {
            // 读取提示词模板
            String templateContent = new String(promptTemplateResource.getInputStream().readAllBytes());
            
            // 将请求对象转换为JSON
            String requestJson = objectMapper.writeValueAsString(request);
            
            // 直接替换占位符（不使用PromptTemplate，避免StringTemplate语法冲突）
            String finalPrompt = templateContent
                    .replace("<requestJson>", requestJson)
                    .replace("<productList>", productListText);
            
            log.debug("✅ Prompt 构建成功，长度: {}", finalPrompt.length());
            
            // 直接创建 Prompt，不使用模板引擎
            return new Prompt(finalPrompt);
            
        } catch (Exception e) {
            log.error("❌ Prompt 构建失败: {}", e.getMessage(), e);
            throw new RuntimeException("Prompt 处理失败", e);
        }
    }
    
    /**
     * 解析AI响应
     */
    private List<ProductAnalyzeVO> parseAIResponse(String aiResponse) {
        try {
            // 清理响应文本（去除可能的markdown代码块标记）
            String cleanedResponse = aiResponse.trim();
            if (cleanedResponse.startsWith("```json")) {
                cleanedResponse = cleanedResponse.substring(7);
            }
            if (cleanedResponse.startsWith("```")) {
                cleanedResponse = cleanedResponse.substring(3);
            }
            if (cleanedResponse.endsWith("```")) {
                cleanedResponse = cleanedResponse.substring(0, cleanedResponse.length() - 3);
            }
            cleanedResponse = cleanedResponse.trim();
            
            // 解析JSON
            List<ProductAnalyzeVO> results = objectMapper.readValue(
                    cleanedResponse, 
                    new TypeReference<List<ProductAnalyzeVO>>() {}
            );
            
            log.info("✅ AI响应解析成功，返回 {} 个商品分析结果", results.size());
            
            return results;
            
        } catch (JsonProcessingException e) {
            log.error("❌ AI响应JSON解析失败: {}", e.getMessage());
            log.error("原始响应: {}", aiResponse);
            throw new RuntimeException("AI响应格式异常，无法解析", e);
        }
    }
    
    /**
     * 生成商品分析缓存key（基于商品名称列表，不包含userId）
     * 只要商品名称列表相同，就使用同一个缓存
     */
    private String generateAnalysisCacheKey(ProductAnalyzeRequest request) {
        // 提取所有商品名称，按顺序拼接
        List<String> productNames = request.getList().stream()
                .map(ProductAnalyzeRequest.ProductItem::getName)
                .filter(name -> name != null && !name.isEmpty())
                .collect(Collectors.toList());
        
        // 使用商品名称列表生成缓存key
        String rawKey = String.join(",", productNames);
        
        // 添加预算和性别作为可选维度（如果提供的话）
        StringBuilder keyBuilder = new StringBuilder(rawKey);
        if (request.getBudget() != null) {
            keyBuilder.append("|budget:").append(request.getBudget());
        }
        if (request.getGender() != null) {
            keyBuilder.append("|gender:").append(request.getGender());
        }
        
        return ANALYSIS_CACHE_KEY_PREFIX + cn.hutool.crypto.digest.MD5.create().digestHex(keyBuilder.toString());
    }
    
    /**
     * 获取缓存的商品分析结果
     */
    @SuppressWarnings("unchecked")
    private List<ProductAnalyzeVO> getCachedAnalysisResult(String cacheKey) {
        try {
            Object cached = redisTemplate.opsForValue().get(cacheKey);
            if (cached instanceof List) {
                return (List<ProductAnalyzeVO>) cached;
            }
            return null;
        } catch (Exception e) {
            log.warn("读取商品分析缓存失败: {}", e.getMessage());
            return null;
        }
    }
    
    /**
     * 缓存商品分析结果
     */
    private void cacheAnalysisResult(String cacheKey, List<ProductAnalyzeVO> result) {
        try {
            redisTemplate.opsForValue().set(cacheKey, result, ANALYSIS_CACHE_TTL_MINUTES, TimeUnit.MINUTES);
            log.info("💾 商品分析结果已缓存: key={}, TTL={}分钟", cacheKey, ANALYSIS_CACHE_TTL_MINUTES);
        } catch (Exception e) {
            log.warn("写入商品分析缓存失败: {}", e.getMessage());
        }
    }
}
