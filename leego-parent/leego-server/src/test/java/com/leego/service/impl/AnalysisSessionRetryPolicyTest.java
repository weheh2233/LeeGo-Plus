package com.leego.service.impl;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.concurrent.TimeoutException;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AnalysisSessionRetryPolicyTest {

    @Test
    void retriesTransientFailureBeforeFirstOutput() {
        assertTrue(AnalysisSessionRetryPolicy.shouldRetry(new TimeoutException(), false));
        assertTrue(AnalysisSessionRetryPolicy.shouldRetry(
                new IllegalStateException(new IOException("connection reset")), false));
    }

    @Test
    void neverRetriesAfterOutputHasStarted() {
        assertFalse(AnalysisSessionRetryPolicy.shouldRetry(new TimeoutException(), true));
    }

    @Test
    void doesNotRetryNonTransientFailure() {
        assertFalse(AnalysisSessionRetryPolicy.shouldRetry(new IllegalArgumentException("bad request"), false));
    }

    @Test
    void detectsNestedTimeout() {
        assertTrue(AnalysisSessionRetryPolicy.isTimeout(
                new IllegalStateException(new TimeoutException("idle timeout"))));
    }
}
