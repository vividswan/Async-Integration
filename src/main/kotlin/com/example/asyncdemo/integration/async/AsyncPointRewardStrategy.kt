package com.example.asyncdemo.integration.async

import com.example.asyncdemo.integration.PointRewardStrategy
import com.example.asyncdemo.order.domain.Order
import com.example.asyncdemo.point.service.PointService
import org.slf4j.LoggerFactory
import org.springframework.context.annotation.Profile
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import org.springframework.stereotype.Component

@Profile("async")
@Component
class AsyncPointRewardStrategy(
    private val pointService: PointService,
    private val pointRewardExecutor: ThreadPoolTaskExecutor
) : PointRewardStrategy {

    private val log = LoggerFactory.getLogger(javaClass)

    override fun rewardPoint(order: Order) {
        log.info("[Async] 별도 스레드로 포인트 지급 요청: orderId={}", order.id)
        pointRewardExecutor.submit {
            try {
                pointService.givePoint(order.id, order.userId, order.amount)
            } catch (e: Exception) {
                log.error("[Async] 포인트 지급 실패 (별도 스레드): orderId={}, error={}", order.id, e.message)
            }
        }
    }
}
