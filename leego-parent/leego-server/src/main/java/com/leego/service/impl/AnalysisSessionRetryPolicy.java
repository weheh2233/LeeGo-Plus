package com.leego.service.impl;

import org.springframework.ai.retry.TransientAiException;
import org.springframework.web.client.ResourceAccessException;

import java.io.IOException;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.TimeoutException;
//判断这次模型异常，值不值得自动重试？
//规则：还没有输出内容且异常属于超时、网络、IO、瞬态 AI 异常 => 允许自动重试
//    已经输出过内容 => 禁止自动重试

final class AnalysisSessionRetryPolicy {

    private AnalysisSessionRetryPolicy() {
    }

    static boolean shouldRetry(Throwable error, boolean hasOutput) {
        return !hasOutput && isRetryable(error);
    }

    static boolean isTimeout(Throwable error) {
        return hasCause(error, TimeoutException.class);
    }

    private static boolean isRetryable(Throwable error) {
        return hasCause(error, TimeoutException.class)
                || hasCause(error, TransientAiException.class)
                || hasCause(error, ResourceAccessException.class)
                || hasCause(error, IOException.class);
    }

    private static boolean hasCause(Throwable error, Class<? extends Throwable> type) {
        Set<Throwable> visited = new HashSet<>();
        Throwable current = error;
        while (current != null && visited.add(current)) {
            if (type.isInstance(current)) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }
}
