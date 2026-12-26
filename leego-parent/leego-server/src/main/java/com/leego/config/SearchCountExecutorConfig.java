package com.leego.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.RejectedExecutionException;

/** 搜索结果展示后的计数写入，与搜索响应解耦。 */
@Configuration
public class SearchCountExecutorConfig {

    @Bean(name = "searchCountExecutor")
    public ThreadPoolTaskExecutor searchCountExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        // 热门搜索常写到同一批商品，串行写入避免计数 UPDATE 互相等待行锁。
        executor.setCorePoolSize(1);
        executor.setMaxPoolSize(1);
        executor.setQueueCapacity(128);
        executor.setThreadNamePrefix("search-count-");
        // 队列满时在请求线程执行，避免静默丢失已经展示的计数。
        executor.setRejectedExecutionHandler((task, pool) -> {
            if (pool.isShutdown()) {
                throw new RejectedExecutionException("搜索计数线程池已关闭");
            }
            task.run();
        });
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(15);
        return executor;
    }
}
