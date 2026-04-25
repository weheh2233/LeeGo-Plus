package com.leego.service.impl;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.crypto.digest.MD5;
import com.leego.dto.AISearchRequest;
import com.leego.entity.UserSearchRecord;
import com.leego.mapper.UserSearchRecordMapper;
import com.leego.records.AISearchResult;
import com.leego.service.AIShopSearchService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.chat.prompt.PromptTemplate;
import org.springframework.ai.document.Document;
import org.springframework.ai.rag.advisor.RetrievalAugmentationAdvisor;
import org.springframework.ai.rag.retrieval.search.VectorStoreDocumentRetriever;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;


import java.util.*;
import java.util.concurrent.TimeUnit;

/**
 * AI智能导购搜索服务实现类
 */
@Slf4j
@Service
public class AIShopSearchServiceImpl implements AIShopSearchService {
    
    @Value("classpath:AI_prompts/ai-shop-search-prompt.txt")
    private Resource promptTemplateResource;
    
    private final ChatClient qwenChatClient;
    private final VectorStore vectorStore;
    private final RedisTemplate<String, Object> redisTemplate;

    @Autowired
    private  UserSearchRecordMapper userSearchRecordMapper;

    private static final String CACHE_KEY_PREFIX = "search:result:";
    private static final String QUERY_VECTOR_PREFIX = "search:query:";
    // ⚠️ 关键修改：延长缓存TTL至24小时，因为跨用户共享的搜索结果可以更长时间有效
    private static final long CACHE_TTL_MINUTES = 24 * 60;  // 24小时 = 1440分钟

    public AIShopSearchServiceImpl(
            @Qualifier("qwenChatClient") ChatClient qwenChatClient,
            VectorStore vectorStore,
            RedisTemplate<String, Object> redisTemplate) {
        this.qwenChatClient = qwenChatClient;
        this.vectorStore = vectorStore;
        this.redisTemplate = redisTemplate;
    }

    @Override
    public AISearchResult search(AISearchRequest request) {
        long startTime = System.currentTimeMillis();
        try {
            // 步骤1：生成缓存key并检查缓存
            String cacheKey = generateCacheKey(request);
            
            AISearchResult cachedResult = getCachedResult(cacheKey);
            if (cachedResult != null) {
                log.info("✅ 命中搜索缓存: key={}", cacheKey);
                
                // 即使命中缓存，也异步保存搜索历史（防止重复）
                saveSearchHistoryAsync(request, cachedResult);
                
                long endTime = System.currentTimeMillis();
                log.info("⏱️ search方法执行时间(缓存): {} ms", (endTime - startTime));
                return cachedResult;
            }
            
            log.info("❌ 未命中缓存，执行AI搜索: key={}", cacheKey);

            // 步骤2：通过向量数据库检索相关商品文档（直接使用用户查询文本进行向量匹配）
            List<Document> documents = searchFromVectorStore(request);

            // 步骤3：调用AI大模型进行智能分析和分类推荐
            AISearchResult result = analyzeAndRecommendByAI(request, documents);
           
            // 步骤4：缓存搜索结果
            cacheResult(cacheKey, result);
            
            // 步骤5：异步保存搜索历史（防止重复）
            saveSearchHistoryAsync(request, result);

            long endTime = System.currentTimeMillis();
            log.info("⏱️ search方法执行时间(完整): {} ms", (endTime - startTime));
            return result;

        } catch (Exception e) {
            long endTime = System.currentTimeMillis();
            log.error("AI智能搜索失败，耗时: {} ms, 错误: {}", (endTime - startTime), e.getMessage(), e);
            throw new RuntimeException("AI服务调用失败，请稍后再试", e);
        }
    }

    /**
     * 生成缓存key（基于搜索内容，不包含userId，实现跨用户缓存共享）
     * 只要 keyword、budget、gender 相同，就使用同一个缓存
     */
    private String generateCacheKey(AISearchRequest request) {
        String semanticQuestion = buildSemanticQuestion(request);
        // ⚠️ 关键修改：移除 userId，只基于搜索内容生成缓存 key
        String rawKey = String.format("%s", semanticQuestion);
        return CACHE_KEY_PREFIX + MD5.create().digestHex(rawKey);
    }

    private String buildSemanticQuestion(AISearchRequest request) {
        StringBuilder sb = new StringBuilder();
        sb.append(request.getKeyword());
        if (request.getBudget() != null) {
            sb.append(" 预算").append(request.getBudget());
        }
        if (request.getGender() != null) {
            sb.append(" 性别").append(request.getGender());
        }
        return sb.toString();
    }

//    @SuppressWarnings("unchecked")
    private AISearchResult getCachedResult(String cacheKey) {
        try {
            Object cached = redisTemplate.opsForValue().get(cacheKey);
            if (cached instanceof AISearchResult) {
                return (AISearchResult) cached;
            }
            return null;
        } catch (Exception e) {
            log.warn("读取缓存失败: {}", e.getMessage());
            return null;
        }
    }

    private void cacheResult(String cacheKey, AISearchResult result) {
        try {
            redisTemplate.opsForValue().set(cacheKey, result, CACHE_TTL_MINUTES, TimeUnit.MINUTES);
            log.info("💾 搜索结果已缓存: key={}, TTL={}分钟", cacheKey, CACHE_TTL_MINUTES);
        } catch (Exception e) {
            log.warn("写入缓存失败: {}", e.getMessage());
        }
    }

    @Async
    public void saveSearchHistoryAsync(AISearchRequest request, AISearchResult result) {
        try {
            String semanticQuestion = buildSemanticQuestion(request);
            Long userId = Long.parseLong(request.getUserId());
            
            // 检查是否已存在相同的搜索记录（防止重复）
            int existCount = userSearchRecordMapper.countByUserIdAndKeyword(userId, semanticQuestion);
            if (existCount > 0) {
                log.info("🔍 搜索历史已存在，跳过保存: userId={}, keyword={}", userId, semanticQuestion);
                return;
            }
            
            // 提取所有商品名称作为搜索结果
            List<String> productNames = new ArrayList<>();
            if (result != null && result.list() != null) {
                result.list().forEach(product -> {
                    if (product.name() != null && !product.name().isEmpty()) {
                        productNames.add(product.name());
                    }
                });
            }
            
            com.fasterxml.jackson.databind.ObjectMapper objectMapper = new com.fasterxml.jackson.databind.ObjectMapper();
            String resultProductIdsJson = objectMapper.writeValueAsString(productNames);

            UserSearchRecord record = new UserSearchRecord();
            record.setUserId(userId);
            record.setKeyword(semanticQuestion);
            record.setResultProductIds(resultProductIdsJson);
            
            userSearchRecordMapper.insert(record);
            
            log.info("📊 搜索历史已保存到MySQL: userId={}, keyword={}, 商品数={}", 
                    userId, semanticQuestion, productNames.size());
                    
        } catch (Exception e) {
            log.warn("⚠️ 保存搜索历史失败: {}", e.getMessage());
            // 不抛出异常，避免影响主流程
        }
    }

    /**
     * 通过向量数据库检索相关商品文档（使用text-embedding-v4模型自动向量化查询）
     */
    private List<Document> searchFromVectorStore(AISearchRequest request) {
        try {
            String queryText = buildSemanticQuestion(request);
            log.info("开始向量搜索，查询: {}", queryText);

            // VectorStore会自动使用配置的text-embedding-v4模型将queryText向量化，然后与商品向量进行相似度匹配
            SearchRequest searchRequest = SearchRequest.builder()
                    .query(queryText)
                    .topK(12)  // 召回候选商品数量
                    .similarityThreshold(0.8)  // 设置相似度阈值，过滤不相关的商品
                    .build();

            List<Document> results = vectorStore.similaritySearch(searchRequest);

            log.info("向量搜索完成，找到 {} 个相关商品（相似度 >= 0.8）", results.size());

            // 打印搜索结果用于调试
            if (!results.isEmpty()) {
                for (int i = 0; i < Math.min(5, results.size()); i++) {
                    Document doc = results.get(i);
                    String contentPreview = doc.getText();
                    if (contentPreview != null && contentPreview.length() > 50) {
                        contentPreview = contentPreview.substring(0, 50) + "...";
                    }
                    log.debug("商品{}: {} (score: {})", i + 1, contentPreview, doc.getScore());
                }
            } else {
                log.warn("⚠️ 未找到任何相关商品，尝试降低相似度阈值...");
                // 如果没有结果，降低阈值重试
                searchRequest = SearchRequest.builder()
                        .query(queryText)
                        .topK(10)
                        .similarityThreshold(0.5)
                        .build();
                results = vectorStore.similaritySearch(searchRequest);
                log.info("降低阈值后找到 {} 个商品", results.size());
            }

            return results;
        } catch (Exception e) {
            log.error("向量数据库搜索失败: {}", e.getMessage(), e);
            log.warn("⚠️ 由于向量搜索失败，返回空列表。请检查阿里云DashScope账户状态或API配置。");
            // 返回空列表，让AI分析阶段能够处理（虽然没有上下文，但至少不会崩溃）
            return Collections.emptyList();
        }
    }

    /**
     * 使用AI大模型分析并生成分类推荐
     */
    private AISearchResult analyzeAndRecommendByAI(AISearchRequest request, List<Document> documents) {


        // 构建商品信息文本
        String productContext = buildProductContext(documents);

        // 检查是否有商品数据
        if ("暂无相关商品数据".equals(productContext)) {
            log.warn("⚠️ 没有可用的商品数据，返回空结果。建议：1) 充值阿里云账户 2) 检查商品数据是否已导入向量数据库");
            return new AISearchResult(Collections.emptyList());
        }

        // 构建AI提示词
        Prompt prompt = buildPrompt(request, productContext);

        // 调用AI模型，直接返回结构化对象
        try {
            long startTime = System.currentTimeMillis();
            log.debug("发送 Prompt 到大模型，长度: {} 字符", prompt.getContents().length());
            
            AISearchResult result = qwenChatClient.prompt(prompt)
                    .call()
                    .entity(AISearchResult.class);

            if (result == null || result.list() == null || result.list().isEmpty()) {
                log.warn("⚠️ AI 返回结果为空或无商品列表");
                return new AISearchResult(Collections.emptyList());
            }

            log.info("✅ AI智能搜索成功，返回 {} 个商品", result.list().size());
            long endTime = System.currentTimeMillis();
            log.info("⏱️ AI智能搜索耗时: {} ms", (endTime - startTime));
            return result;
            
        } catch(Exception e){
            log.error("❌ AI智能搜索解析失败: {}", e.getMessage(), e);
            throw new RuntimeException("AI服务响应异常，请稍后再试", e);
        }
    }

    /**
     * 构建商品信息上下文（AI可读的自然语言格式）
     * 注意：由于 goods.json 是纯文本格式，Document 的 content 包含原始文本
     * 需要从 content 中提取结构化信息，而不是从 metadata
     */
    private String buildProductContext(List<Document> documents) {
        if (CollUtil.isEmpty(documents)) {
            log.warn("⚠️ 向量数据库未找到相关商品！documents 为空");
            return "暂无相关商品数据";
        }

        StringBuilder sb = new StringBuilder();
        sb.append("以下是 ").append(documents.size()).append(" 个候选商品的详细信息：\n\n");

        for (int i = 0; i < documents.size(); i++) {
            Document doc = documents.get(i);
            
            // ✅ 关键修正：从 content 获取原始文本，而不是从 metadata
            String content = doc.getText();
            
            if (content != null && !content.isEmpty()) {
                // 直接使用原始文本内容（已包含商品名、价格等完整信息）
                sb.append("【商品 ").append(i + 1).append("】\n");
                sb.append(content.trim()).append("\n\n");
            } else {
                log.warn("文档 {} 的内容为空", i);
            }
        }

        log.debug("构建的商品上下文长度: {} 字符", sb.length());
        return sb.toString();
    }

    /**
     * 从 metadata 中获取值，尝试多个可能的 key 名称
     */
    private String getMetadataValue(Map<String, Object> metadata, String... possibleKeys) {
        for (String key : possibleKeys) {
            Object value = metadata.get(key);
            if (value != null) {
                return value.toString();
            }
        }
        return null;
    }

    /**
     * 构建AI提示词（使用PromptTemplate自动替换占位符）
     */
    private Prompt buildPrompt(AISearchRequest request, String productContext) {
        try {
            // 处理预算字段
            String budgetStr = "";
            if (request.getBudget() != null) {
                budgetStr = "- 预算: " + request.getBudget() + "元\n";
            }
                
            // 处理性别字段
            String genderStr = "";
            if (request.getGender() != null) {
                genderStr = "- 性别: " + request.getGender() + "\n";
            }
                
            // 读取提示词模板
            String templateContent = new String(promptTemplateResource.getInputStream().readAllBytes());
            
            // 使用 PromptTemplate 自动替换占位符
            PromptTemplate promptTemplate = new PromptTemplate(templateContent);
            
            // 创建参数映射
            Map<String, Object> variables = new HashMap<>();
            variables.put("keyword", request.getKeyword());
            variables.put("budget", budgetStr);
            variables.put("gender", genderStr);
            variables.put("productContext", productContext);
            
            // 渲染模板并创建 Prompt
            Prompt prompt = promptTemplate.create(variables);
                
            log.debug("✅ Prompt 模板渲染成功，长度: {}", prompt.getContents().length());
                
            return prompt;
                
        } catch (Exception e) {
            log.error("❌ Prompt 模板渲染失败: {}", e.getMessage(), e);
            throw new RuntimeException("Prompt 模板处理失败", e);
        }
    }


}
