package com.leego.service;

import com.leego.dto.PageQuery;
import com.leego.result.PageResult;
import com.leego.vo.AnalysisHistoryVO;

public interface AnalysisHistoryService {

    /**
     * 分页查询当前登录用户的分析历史。
     *
     * @param pageQuery   分页参数
     * @param tokenUserId JWT 中的用户ID，不接受客户端传入
     */
    PageResult<AnalysisHistoryVO> getAnalysisHistoryList(PageQuery pageQuery, Long tokenUserId);
}
