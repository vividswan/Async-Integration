package com.example.asyncdemo.integration.kafka

import com.example.asyncdemo.integration.PointRewardStrategy
import com.example.asyncdemo.order.domain.Order
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Profile
import org.springframework.kafka.core.KafkaTemplate
import org.springframework.stereotype.Component

@Profile("kafka")
@Component
class KafkaPointRewardStrategy(
    private val kafkaTemplate: KafkaTemplate<String, PointRewardMessage>,
    @Value("\${app.kafka.topic}") private val topic: String
) : PointRewardStrategy {

    private val log = LoggerFactory.getLogger(javaClass)

    override fun rewardPoint(order: Order) {
        val message = PointRewardMessage(
            orderId = order.id,
            userId = order.userId,
            amount = order.amount
        )
        kafkaTemplate.send(topic, order.id.toString(), message)
        log.info("[Kafka] 메시지 발행 완료: topic={}, orderId={}", topic, order.id)
    }
}
