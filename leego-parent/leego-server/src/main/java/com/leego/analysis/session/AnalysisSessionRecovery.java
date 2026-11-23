package com.leego.analysis.session;

import com.leego.mapper.AnalysisSessionMessageMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Slf4j
@Component
@RequiredArgsConstructor
public class AnalysisSessionRecovery {

    private final AnalysisSessionMessageMapper messageMapper;
    private final LocalDateTime processStartedAt = LocalDateTime.now();

    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void recoverOrphanedGeneratingMessages() {
        int recovered = messageMapper.failOrphanedGeneratingMessages(processStartedAt);
        if (recovered > 0) {
            log.warn("已回收服务重启前遗留的VIP追问消息: count={}", recovered);
        }
    }
}
