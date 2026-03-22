package com.example.asyncdemo.kafka

import com.example.asyncdemo.integration.kafka.PointRewardMessage
import com.example.asyncdemo.order.service.CreateOrderRequest
import com.example.asyncdemo.order.service.OrderService
import com.example.asyncdemo.point.repository.PointRewardRepository
import com.example.asyncdemo.support.IntegrationTestBase
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.kotlin.atMost
import org.awaitility.kotlin.await
import org.awaitility.kotlin.untilNotNull
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.kafka.core.KafkaTemplate
import org.springframework.test.context.ActiveProfiles
import java.math.BigDecimal
import java.time.Duration

@ActiveProfiles("test", "kafka")
class KafkaIntegrationTest : IntegrationTestBase() {

    @Autowired
    lateinit var orderService: OrderService

    @Autowired
    lateinit var pointRewardRepository: PointRewardRepository

    @Autowired
    lateinit var kafkaTemplate: KafkaTemplate<String, PointRewardMessage>

    @Value("\${app.kafka.topic}")
    lateinit var topic: String

    @Test
    @DisplayName("카프카 방식: 주문 생성 후 메시지를 통해 포인트가 비동기로 지급된다")
    fun kafkaAsyncPointReward() {
        val order = orderService.createOrder(
            CreateOrderRequest(userId = 1L, productName = "카프카 상품", amount = BigDecimal("15000"))
        )

        await atMost Duration.ofSeconds(10) untilNotNull {
            pointRewardRepository.findByOrderId(order.id)
        }

        val reward = pointRewardRepository.findByOrderId(order.id)!!
        assertThat(reward.amount).isEqualByComparingTo(BigDecimal("15000"))
        assertThat(reward.userId).isEqualTo(1L)
    }

    @Test
    @DisplayName("카프카 방식: 동일 orderId 메시지가 중복 수신돼도 포인트는 한 번만 지급된다 (멱등 소비자)")
    fun kafkaIdempotency() {
        val order = orderService.createOrder(
            CreateOrderRequest(userId = 1L, productName = "멱등성 상품", amount = BigDecimal("20000"))
        )

        // 첫 번째 메시지 처리 완료 대기
        await atMost Duration.ofSeconds(10) untilNotNull {
            pointRewardRepository.findByOrderId(order.id)
        }

        // 동일 orderId로 중복 메시지를 직접 재발행 (네트워크 재전송, 컨슈머 재시작 등 시뮬레이션)
        kafkaTemplate.send(
            topic,
            order.id.toString(),
            PointRewardMessage(orderId = order.id, userId = 1L, amount = BigDecimal("20000"))
        )

        // 중복 메시지 처리 시간 대기
        Thread.sleep(2000)

        // 중복 처리에도 포인트는 1건만 존재해야 함
        val rewardsForOrder = pointRewardRepository.findAll().filter { it.orderId == order.id }
        assertThat(rewardsForOrder).hasSize(1)
    }
}
