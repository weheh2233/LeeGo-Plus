package com.leego.service.impl;

import com.leego.analysis.session.AnalysisSessionRecovery;
import com.leego.mapper.AnalysisSessionMessageMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AnalysisSessionRecoveryTest {

    @Test
    void recoversMessagesCreatedBeforeCurrentProcessStarted() {
        AnalysisSessionMessageMapper mapper = mock(AnalysisSessionMessageMapper.class);
        when(mapper.failOrphanedGeneratingMessages(org.mockito.ArgumentMatchers.any())).thenReturn(2);
        AnalysisSessionRecovery recovery = new AnalysisSessionRecovery(mapper);

        recovery.recoverOrphanedGeneratingMessages();

        ArgumentCaptor<LocalDateTime> cutoff = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(mapper).failOrphanedGeneratingMessages(cutoff.capture());
        assertFalse(cutoff.getValue().isAfter(LocalDateTime.now()));
    }
}
