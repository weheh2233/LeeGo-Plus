package com.leego.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.ThreadPoolExecutor;

/** hybrid 搜索中供关键词召回使用的有界线程池。 */
@Configuration
public class ProductRecallExecutorConfig {

    @Bean(name = "productRecallExecutor")
    public ThreadPoolTaskExecutor productRecallExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(4);
        executor.setMaxPoolSize(4);
        executor.setQueueCapacity(32);
        executor.setThreadNamePrefix("product-recall-");
        // 显式拒绝，让调用方记录回退到串行；CallerRuns 会隐藏这次退化。
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(30);
        return executor;
    }
}
