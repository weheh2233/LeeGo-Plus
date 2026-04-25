package com.leego.service;



import com.leego.dto.PageQuery;
import com.leego.result.PageResult;
import com.leego.vo.BrowseHistoryIdVO;

public interface UserBrowseHistoryService {

    PageResult<BrowseHistoryIdVO> getBrowseHistoryList(PageQuery pageQuery, Long tokenUserId);

    void deleteBrowseHistory(Long historyId, Long tokenUserId);
}
