package com.leego.service.impl;

import com.leego.dto.PageQuery;
import com.leego.entity.UserSearchRecord;
import com.leego.entity.ProductAiAnalysis;
import com.leego.mapper.ProductAiAnalysisMapper;
import com.leego.mapper.UserSearchRecordMapper;
import com.leego.result.PageResult;
import com.leego.vo.BrowseHistoryIdVO;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class UserBrowseHistoryServiceImplTest {

    @Test
    void exposesLatestAnalyzedProductForRestoringHistory() {
        UserSearchRecordMapper searchMapper = mock(UserSearchRecordMapper.class);
        ProductAiAnalysisMapper analysisMapper = mock(ProductAiAnalysisMapper.class);
        UserBrowseHistoryServiceImpl service = new UserBrowseHistoryServiceImpl(searchMapper, analysisMapper);

        UserSearchRecord withAnalysis = new UserSearchRecord();
        withAnalysis.setId(1L);
        withAnalysis.setUserId(7L);
        withAnalysis.setQueryId("q_1");
        withAnalysis.setKeyword("无线耳机");
        withAnalysis.setResultProductIds("11,12,13");

        UserSearchRecord withoutAnalysis = new UserSearchRecord();
        withoutAnalysis.setId(2L);
        withoutAnalysis.setUserId(7L);
        withoutAnalysis.setQueryId("q_2");
        withoutAnalysis.setKeyword("机械键盘");
        withoutAnalysis.setResultProductIds("21,22");

        when(searchMapper.countByUserId(7L)).thenReturn(2L);
        when(searchMapper.selectPageByUserId(7L, 0, 10)).thenReturn(List.of(withAnalysis, withoutAnalysis));
        ProductAiAnalysis latest = new ProductAiAnalysis();
        latest.setAnalysisId("a_12");
        latest.setProductId(12L);
        when(analysisMapper.selectLatestByQueryIdAndUser(7L, "q_1")).thenReturn(latest);

        PageResult<BrowseHistoryIdVO> result = service.getBrowseHistoryList(new PageQuery(), 7L);

        assertEquals(2, result.getRecords().size());
        assertEquals(12L, result.getRecords().get(0).getLastAnalyzedProductId());
        assertEquals("a_12", result.getRecords().get(0).getLastAnalysisId());
        assertNull(result.getRecords().get(1).getLastAnalyzedProductId());
    }
}
