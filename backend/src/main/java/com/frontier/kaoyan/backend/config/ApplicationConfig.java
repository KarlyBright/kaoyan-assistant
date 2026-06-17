package com.frontier.kaoyan.backend.config;

import java.util.concurrent.Executor;
import org.springframework.boot.task.TaskExecutorBuilder;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.TaskExecutor;

@Configuration
@EnableConfigurationProperties(AppProperties.class)
public class ApplicationConfig {

    @Bean(name = "chatStreamExecutor")
    public Executor chatStreamExecutor(TaskExecutorBuilder taskExecutorBuilder) {
        TaskExecutor taskExecutor = taskExecutorBuilder
            .threadNamePrefix("chat-stream-")
            .corePoolSize(2)
            .maxPoolSize(4)
            .queueCapacity(0)
            .build();
        return taskExecutor;
    }
}
