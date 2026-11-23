package com.leego.config;

import com.leego.index.ProductIndexSyncProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** 商品索引全量构建用的有界线程池，并开启 @Scheduled 支持。 */
@EnableScheduling
@Configuration
public class IndexSyncConfig {

    /** 有界线程池，全量导入/重建使用；队列满时由提交线程自己执行。 */
    @Bean(name = "productIndexExecutor", destroyMethod = "shutdown")
    public ExecutorService productIndexExecutor(ProductIndexSyncProperties properties) {
        int poolSize = Math.max(1, properties.getThreads());
        return new ThreadPoolExecutor(
                poolSize,
                poolSize,
                60L,
                TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(Math.max(1, properties.getQueueCapacity())),
                Thread.ofPlatform().name("product-index-", 1).factory(),
                // 队列打满时由提交线程自己执行，形成背压。
                new ThreadPoolExecutor.CallerRunsPolicy());
    }
}
