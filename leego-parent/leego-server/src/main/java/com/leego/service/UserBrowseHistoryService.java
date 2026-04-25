package com.leego.service;



import com.leego.dto.PageQuery;
import com.leego.result.PageResult;
import com.leego.vo.BrowseHistoryIdVO;

public interface UserBrowseHistoryService {

    PageResult<BrowseHistoryIdVO> getBrowseHistoryList(PageQuery pageQuery, Long tokenUserId);

    void deleteBrowseHistory(Long historyId, Long tokenUserId);

    /**
     * 清空用户所有浏览历史
     *
     * @param tokenUserId 用户ID
     */
    void clearAllBrowseHistory(Long tokenUserId);
}
