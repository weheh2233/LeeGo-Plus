package com.leego.service.impl;

import com.leego.dto.PageQuery;
import com.leego.entity.UserSearchRecord;
import com.leego.entity.ProductAiAnalysis;
import com.leego.exception.BusinessException;
import com.leego.mapper.ProductAiAnalysisMapper;
import com.leego.mapper.UserSearchRecordMapper;
import com.leego.result.PageResult;
import com.leego.service.UserBrowseHistoryService;
import com.leego.vo.BrowseHistoryIdVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class UserBrowseHistoryServiceImpl implements UserBrowseHistoryService {

    private final UserSearchRecordMapper userSearchRecordMapper;
    private final ProductAiAnalysisMapper productAiAnalysisMapper;

    @Override
    public PageResult<BrowseHistoryIdVO> getBrowseHistoryList(PageQuery pageQuery, Long tokenUserId) {
        if (tokenUserId == null) {
            throw new BusinessException(403, "用户未登录");
        }

        Integer pageNum = pageQuery.getPageNum();
        Integer pageSize = pageQuery.getPageSize();
        Integer offset = (pageNum - 1) * pageSize;

        long total = userSearchRecordMapper.countByUserId(tokenUserId);

        List<UserSearchRecord> records = userSearchRecordMapper.selectPageByUserId(
                tokenUserId, offset, pageSize);

        List<BrowseHistoryIdVO> voList = records.stream()
                .map(this::convertToVO)
                .collect(Collectors.toList());

        log.info("查询浏览历史列表成功: userId={}, total={}, pageNum={}, pageSize={}",
                tokenUserId, total, pageNum, pageSize);

        return new PageResult<>(total, voList);
    }

    @Override
    public void deleteBrowseHistory(Long historyId, Long tokenUserId) {
        if (tokenUserId == null) {
            throw new BusinessException(403, "用户未登录");
        }

        int rows = userSearchRecordMapper.deleteByIdAndUserId(historyId, tokenUserId);

        if (rows == 0) {
            throw new BusinessException(404, "浏览记录不存在或无权限删除");
        }

        log.info("删除浏览历史成功: userId={}, historyId={}", tokenUserId, historyId);
    }

    @Override
    public void clearAllBrowseHistory(Long tokenUserId) {
        if (tokenUserId == null) {
            throw new BusinessException(403, "用户未登录");
        }

        int rows = userSearchRecordMapper.deleteAllByUserId(tokenUserId);

        log.info("清空浏览历史成功: userId={}, deletedCount={}", tokenUserId, rows);
    }

    private BrowseHistoryIdVO convertToVO(UserSearchRecord record) {
        ProductAiAnalysis latest = latestAnalysis(record);
        return BrowseHistoryIdVO.builder()
                .id(record.getId())
                .userId(String.valueOf(record.getUserId()))
                .msg(record.getKeyword())
                .queryId(record.getQueryId())
                .resultProductIds(record.getResultProductIds())
                .lastAnalyzedProductId(latest == null ? null : latest.getProductId())
                .lastAnalysisId(latest == null ? null : latest.getAnalysisId())
                .budget(record.getBudget())
                .viewedAt(record.getLastActiveAt() == null ? record.getCreatedAt() : record.getLastActiveAt())
                .build();
    }

    /**
     * 每条历史记录定位一次最近分析的商品，一页最多十条轻量索引查询。
     */
    private ProductAiAnalysis latestAnalysis(UserSearchRecord record) {
        if (record.getQueryId() == null || record.getQueryId().isBlank()) {
            return null;
        }
        return productAiAnalysisMapper.selectLatestByQueryIdAndUser(
                record.getUserId(), record.getQueryId());
    }
}
