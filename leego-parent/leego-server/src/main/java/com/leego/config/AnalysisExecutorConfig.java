package com.leego.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** 商品分析用的有界线程池：队列满时直接拒绝，由控制器返回 429。 */
@Configuration
public class AnalysisExecutorConfig {

    /** 8 并发、队列 20：按 180 秒 SSE 超时倒推，不让任务等到前端已经断开。 */
    @Bean(name = "analysisExecutor", destroyMethod = "shutdown")
    public ExecutorService analysisExecutor() {
        return new ThreadPoolExecutor(
                8,
                8,
                0L,
                TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(20),
                Thread.ofPlatform().name("analysis-worker-", 1).factory(),
                new ThreadPoolExecutor.AbortPolicy());
    }
}
