package com.leego.controller;


import com.leego.dto.PageQuery;
import com.leego.result.PageResult;
import com.leego.result.Result;
import com.leego.service.UserBrowseHistoryService;
import com.leego.vo.BrowseHistoryIdVO;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class UserBrowseHistoryController {

    private final UserBrowseHistoryService userBrowseHistoryService;


    @GetMapping("/history/browse")
    public Result<PageResult<BrowseHistoryIdVO>> getBrowseHistoryList(@Valid PageQuery pageQuery,
                                                                       HttpServletRequest request) {
        Long tokenUserId = (Long) request.getAttribute("userId");

        PageResult<BrowseHistoryIdVO> pageResult = userBrowseHistoryService.getBrowseHistoryList(pageQuery, tokenUserId);

        return Result.success(pageResult);
    }

    @DeleteMapping("/history/browse/{historyId}")
    public Result<Void> deleteBrowseHistory(@PathVariable Long historyId, HttpServletRequest request) {
        Long tokenUserId = (Long) request.getAttribute("userId");

        userBrowseHistoryService.deleteBrowseHistory(historyId, tokenUserId);

        return Result.success("删除成功", null);
    }
}
