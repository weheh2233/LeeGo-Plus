package com.leego.service.impl;

import com.leego.dto.PageQuery;
import com.leego.entity.Product;
import com.leego.entity.ProductAiAnalysis;
import com.leego.exception.BusinessException;
import com.leego.mapper.ProductAiAnalysisMapper;
import com.leego.mapper.ProductMapper;
import com.leego.result.PageResult;
import com.leego.service.AnalysisHistoryService;
import com.leego.vo.AnalysisHistoryVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class AnalysisHistoryServiceImpl implements AnalysisHistoryService {

    private final ProductAiAnalysisMapper analysisMapper;
    private final ProductMapper productMapper;

    @Override
    public PageResult<AnalysisHistoryVO> getAnalysisHistoryList(PageQuery pageQuery, Long tokenUserId) {
        if (tokenUserId == null) {
            throw new BusinessException(403, "用户未登录");
        }

        Integer pageNum = pageQuery.getPageNum();
        Integer pageSize = pageQuery.getPageSize();
        int offset = (pageNum - 1) * pageSize;

        long total = analysisMapper.countByUserId(tokenUserId);
        if (total == 0) {
            return new PageResult<>(0L, List.of());
        }

        List<ProductAiAnalysis> rows =
                analysisMapper.selectHistoryPageByUserId(tokenUserId, offset, pageSize);
        Map<Long, Product> productMap = loadProducts(rows);

        List<AnalysisHistoryVO> records = rows.stream()
                .map(row -> toVO(row, productMap.get(row.getProductId())))
                .toList();

        log.info("查询分析历史成功: userId={}, total={}, pageNum={}, pageSize={}",
                tokenUserId, total, pageNum, pageSize);
        return new PageResult<>(total, records);
    }

    private Map<Long, Product> loadProducts(List<ProductAiAnalysis> rows) {
        List<Long> productIds = rows.stream()
                .map(ProductAiAnalysis::getProductId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (productIds.isEmpty()) {
            return Map.of();
        }
        return productMapper.selectBatchIds(productIds).stream()
                .collect(Collectors.toMap(Product::getId, product -> product, (left, right) -> left));
    }

    private AnalysisHistoryVO toVO(ProductAiAnalysis analysis, Product product) {
        return AnalysisHistoryVO.builder()
                .analysisId(analysis.getAnalysisId())
                .productId(analysis.getProductId())
                .productName(product == null ? null : product.getName())
                .brand(product == null ? null : product.getBrand())
                .category(product == null ? null : product.getCategory())
                .queryId(analysis.getQueryId())
                .budget(analysis.getBudget())
                .ligouValue(analysis.getLigouValue())
                .ligouLevel(analysis.getLigouLevel())
                .summary(analysis.getSummary())
                .createdAt(analysis.getCreatedAt())
                .build();
    }
}
