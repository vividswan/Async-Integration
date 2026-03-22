package com.example.asyncdemo.integration.sync

import com.example.asyncdemo.integration.PointRewardStrategy
import com.example.asyncdemo.order.domain.Order
import com.example.asyncdemo.point.service.PointService
import org.slf4j.LoggerFactory
import org.springframework.context.annotation.Profile
import org.springframework.stereotype.Component

@Profile("sync")
@Component
class SyncPointRewardStrategy(
    private val pointService: PointService
) : PointRewardStrategy {

    private val log = LoggerFactory.getLogger(javaClass)

    override fun rewardPoint(order: Order) {
        log.info("[Sync] 동기 방식으로 포인트 지급 호출: orderId={}", order.id)
        pointService.givePoint(order.id, order.userId, order.amount)
    }
}
