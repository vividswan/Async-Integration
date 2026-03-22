package com.example.asyncdemo.integration.outbox

import com.example.asyncdemo.integration.PointRewardStrategy
import com.example.asyncdemo.integration.kafka.PointRewardMessage
import com.example.asyncdemo.order.domain.Order
import com.fasterxml.jackson.databind.ObjectMapper
import org.slf4j.LoggerFactory
import org.springframework.context.annotation.Profile
import org.springframework.stereotype.Component

@Profile("outbox")
@Component
class OutboxPointRewardStrategy(
    private val outboxRepository: OutboxRepository,
    private val objectMapper: ObjectMapper
) : PointRewardStrategy {

    private val log = LoggerFactory.getLogger(javaClass)

    override fun rewardPoint(order: Order) {
        val payload = objectMapper.writeValueAsString(
            PointRewardMessage(orderId = order.id, userId = order.userId, amount = order.amount)
        )
        outboxRepository.save(
            OutboxEntry(messageType = "ORDER_CREATED", payload = payload)
        )
        log.info("[Outbox] 아웃박스 테이블에 메시지 저장 (같은 트랜잭션): orderId={}", order.id)
    }
}
