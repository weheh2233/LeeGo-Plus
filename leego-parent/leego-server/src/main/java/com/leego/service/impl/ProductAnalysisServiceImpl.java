package com.leego.service.impl;

import com.leego.entity.PlatformPrice;
import com.leego.entity.Product;
import com.leego.mapper.PlatformPriceMapper;
import com.leego.mapper.ProductMapper;
import com.leego.records.ProductAnalyzeVO;
import com.leego.service.ProductAnalysisService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;
import java.util.stream.Collectors;

/**
 * AI深度决策分析服务实现类（重构版）
 *
 * 安全设计：
 * - 只接收 productId，不信任客户端传递的商品信息
 * - 从 MySQL 查询商品事实数据
 * - userId 从 JWT Token 中获取
 *
 * TODO P2 阶段：
 * - 实现完整的程序化评分引擎（需求匹配、预算适配等5个维度）
 * - 接入 AI 模型生成分析文本
 * - 实现证据检索和置信度计算
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProductAnalysisServiceImpl implements ProductAnalysisService {

    private final ProductMapper productMapper;
    private final PlatformPriceMapper platformPriceMapper;

    @Override
    public ProductAnalyzeVO analyzeProduct(Long productId, Long userId, String queryId, Double budget) {
        long startTime = System.currentTimeMillis();

        try {
            log.info("开始商品分析: productId={}, userId={}, queryId={}, budget={}",
                productId, userId, queryId, budget);

            // 1. 从 MySQL 查询商品事实数据
            Product product = productMapper.selectById(productId);
            if (product == null) {
                log.warn("商品不存在: productId={}", productId);
                throw new RuntimeException("商品不存在");
            }

            // 2. 查询商品的所有平台价格
            List<PlatformPrice> platformPrices = platformPriceMapper.selectByProductId(productId);
            if (platformPrices.isEmpty()) {
                log.warn("商品没有可用的平台报价: productId={}", productId);
                throw new RuntimeException("该商品暂无可用报价");
            }

            // 3. 计算最低价格
            BigDecimal minPrice = platformPrices.stream()
                .map(PlatformPrice::getPrice)
                .min(BigDecimal::compareTo)
                .orElse(BigDecimal.ZERO);

            // 4. 构建平台价格列表
            List<ProductAnalyzeVO.PlatformInfo> platforms = platformPrices.stream()
                .map(pp -> new ProductAnalyzeVO.PlatformInfo(
                    String.valueOf(pp.getPlatformId()),
                    pp.getShopName(),
                    pp.getPrice().doubleValue()
                ))
                .collect(Collectors.toList());

            // 5. TODO: 调用 AI 模型进行分析（当前返回基础信息）
            // 未来这里会调用 qwen 模型，基于商品事实和预算生成理购值和分析
            ProductAnalyzeVO result = ProductAnalyzeVO.builder()
                .productId(productId)
                .productName(product.getName())
                .brand(product.getBrand())
                .category(product.getCategory())
                .minPrice(minPrice.doubleValue())
                .platforms(platforms)
                // TODO: 添加 AI 分析字段
                .ligouValue(0) // 待实现程序化评分
                .ligouLevel("待分析") // 待实现
                .summary("商品分析功能正在重构中，当前返回基础信息")
                .build();

            long endTime = System.currentTimeMillis();
            log.info("⏱️ 商品分析完成: productId={}, 耗时={} ms", productId, (endTime - startTime));

            return result;

        } catch (Exception e) {
            log.error("商品分析失败: productId={}", productId, e);
            throw new RuntimeException("商品分析失败: " + e.getMessage(), e);
        }
    }

    @Override
    public List<ProductAnalyzeVO> analyzeBatchProducts(List<Long> productIds, Long userId, String queryId, Double budget) {
        return productIds.stream()
            .map(productId -> analyzeProduct(productId, userId, queryId, budget))
            .collect(Collectors.toList());
    }
}
