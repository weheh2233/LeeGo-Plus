package com.leego.controller;

import com.leego.dto.PageQuery;
import com.leego.result.PageResult;
import com.leego.result.Result;
import com.leego.service.AnalysisHistoryService;
import com.leego.vo.AnalysisHistoryVO;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class AnalysisHistoryController {

    private final AnalysisHistoryService analysisHistoryService;

    /**
     * 分页查询当前登录用户的分析历史。用户身份只取 JWT，不接受客户端 userId。
     */
    @GetMapping("/history/analysis")
    public Result<PageResult<AnalysisHistoryVO>> getAnalysisHistoryList(
            @Valid PageQuery pageQuery,
            HttpServletRequest request
    ) {
        Long tokenUserId = (Long) request.getAttribute("userId");
        return Result.success(analysisHistoryService.getAnalysisHistoryList(pageQuery, tokenUserId));
    }
}
