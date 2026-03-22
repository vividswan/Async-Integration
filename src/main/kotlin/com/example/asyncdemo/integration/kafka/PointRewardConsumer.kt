package com.example.asyncdemo.integration.kafka

import com.example.asyncdemo.point.service.PointService
import org.slf4j.LoggerFactory
import org.springframework.context.annotation.Profile
import org.springframework.kafka.annotation.KafkaListener
import org.springframework.stereotype.Component

@Profile("kafka", "outbox")
@Component
class PointRewardConsumer(
    private val pointService: PointService
) {
    private val log = LoggerFactory.getLogger(javaClass)

    @KafkaListener(topics = ["\${app.kafka.topic}"], groupId = "point-reward-group")
    fun consume(message: PointRewardMessage) {
        log.info("[Consumer] 메시지 수신: orderId={}", message.orderId)
        pointService.givePoint(message.orderId, message.userId, message.amount)
    }
}
