package com.leego.controller;

import com.leego.dto.AnalysisSessionMessageRequest;
import com.leego.records.AnalysisSessionHistoryVO;
import com.leego.records.AnalysisSessionVO;
import com.leego.records.ProductAnalyzeVO;
import com.leego.records.VipPermissionVO;
import com.leego.result.Result;
import com.leego.service.AnalysisSessionService;
import com.leego.service.VipRecommendationSelectionService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@Slf4j
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/analysis-sessions")
public class AnalysisSessionController {

    private final AnalysisSessionService analysisSessionService;
    private final VipRecommendationSelectionService recommendationSelectionService;

    @GetMapping("/vip-permission")
    public Result<VipPermissionVO> vipPermission(HttpServletRequest request) {
        return Result.success(analysisSessionService.checkPermission(userId(request)));
    }

    @PostMapping("/{analysisId}")
    public Result<AnalysisSessionVO> getOrCreate(
            @PathVariable String analysisId,
            HttpServletRequest request
    ) {
        try {
            return Result.success(analysisSessionService.getOrCreate(userId(request), analysisId));
        } catch (SecurityException e) {
            return Result.error(403, e.getMessage());
        } catch (IllegalArgumentException e) {
            return Result.error(400, e.getMessage());
        } catch (Exception e) {
            log.error("创建VIP追问会话失败: analysisId={}", analysisId, e);
            return Result.error("追问会话创建失败，请稍后重试");
        }
    }

    @GetMapping("/{sessionId}/messages")
    public Result<AnalysisSessionHistoryVO> history(
            @PathVariable String sessionId,
            @RequestParam(required = false) Long before,
            @RequestParam(required = false) Integer limit,
            HttpServletRequest request
    ) {
        try {
            return Result.success(analysisSessionService.history(userId(request), sessionId, before, limit));
        } catch (SecurityException e) {
            return Result.error(403, e.getMessage());
        } catch (IllegalArgumentException e) {
            return Result.error(400, e.getMessage());
        } catch (Exception e) {
            log.error("读取VIP追问历史失败: sessionId={}", sessionId, e);
            return Result.error("追问历史读取失败，请稍后重试");
        }
    }

    /** 选择推荐卡片中的商品，创建新的搜索上下文并进入标准深度分析。 */
    @PostMapping("/{sessionId}/recommendations/{productId}/analyze")
    public Result<ProductAnalyzeVO> analyzeRecommendation(
            @PathVariable String sessionId,
            @PathVariable Long productId,
            HttpServletRequest request
    ) {
        try {
            return Result.success(recommendationSelectionService.analyzeRecommendedProduct(
                    userId(request), sessionId, productId));
        } catch (SecurityException e) {
            return Result.error(403, e.getMessage());
        } catch (IllegalArgumentException e) {
            return Result.error(400, e.getMessage());
        } catch (Exception e) {
            log.error("选择VIP推荐商品分析失败: sessionId={}, productId={}", sessionId, productId, e);
            return Result.error("推荐商品分析失败，请稍后重试");
        }
    }

    @PostMapping(value = "/{sessionId}/messages", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @ResponseStatus(HttpStatus.OK)
    public SseEmitter send(
            @PathVariable String sessionId,
            @RequestBody AnalysisSessionMessageRequest body,
            HttpServletRequest request
    ) {
        try {
            return analysisSessionService.send(userId(request), sessionId, body);
        } catch (SecurityException e) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, e.getMessage(), e);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage(), e);
        } catch (IllegalStateException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, e.getMessage(), e);
        }
    }

    private Long userId(HttpServletRequest request) {
        return (Long) request.getAttribute("userId");
    }
}
