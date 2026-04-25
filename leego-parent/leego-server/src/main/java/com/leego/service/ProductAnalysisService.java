package com.leego.service;

import com.leego.dto.ProductAnalyzeRequest;
import com.leego.records.ProductAnalyzeVO;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;

import java.util.List;

/**
 * AI深度决策分析服务接口
 */
public interface ProductAnalysisService {
    
    /**
     * 对商品进行AI深度决策分析（非流式）
     * 
     * @param request 分析请求参数
     * @return 商品分析结果列表
     */
    List<ProductAnalyzeVO> analyzeProductsSync(ProductAnalyzeRequest request);
    
    /**
     * 对商品进行AI深度决策分析（流式输出）
     * 
     * @param request 分析请求参数
     * @return SSE流式响应
     */
    Flux<ServerSentEvent<String>> analyzeProducts(ProductAnalyzeRequest request);
}
