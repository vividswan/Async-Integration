package com.example.asyncdemo.integration.async

import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Profile
import org.springframework.scheduling.annotation.EnableAsync
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor

@Profile("async")
@Configuration
@EnableAsync
class AsyncConfig {

    @Bean("pointRewardExecutor")
    fun pointRewardExecutor(
        @Value("\${app.async.core-size:5}") coreSize: Int,
        @Value("\${app.async.max-size:50}") maxSize: Int,
        @Value("\${app.async.queue-capacity:100}") queueCapacity: Int
    ): ThreadPoolTaskExecutor {
        return ThreadPoolTaskExecutor().apply {
            corePoolSize = coreSize
            maxPoolSize = maxSize
            setQueueCapacity(queueCapacity)
            setThreadNamePrefix("point-reward-")
            initialize()
        }
    }
}
