package com.leego.service;

import com.leego.dto.AnalysisSessionMessageRequest;
import com.leego.records.AnalysisSessionHistoryVO;
import com.leego.records.AnalysisSessionVO;
import com.leego.records.VipPermissionVO;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

public interface AnalysisSessionService {

    VipPermissionVO checkPermission(Long userId);

    AnalysisSessionVO getOrCreate(Long userId, String analysisId);

    AnalysisSessionHistoryVO history(Long userId, String sessionId, Long before, Integer limit);

    SseEmitter send(Long userId, String sessionId, AnalysisSessionMessageRequest request);
}
