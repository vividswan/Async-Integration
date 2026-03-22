package com.example.asyncdemo.outbox

import com.example.asyncdemo.integration.outbox.OutboxEntry
import com.example.asyncdemo.integration.outbox.OutboxRepository
import com.example.asyncdemo.integration.outbox.OutboxStatus
import com.example.asyncdemo.order.service.CreateOrderRequest
import com.example.asyncdemo.order.service.OrderService
import com.example.asyncdemo.point.repository.PointRewardRepository
import com.example.asyncdemo.support.IntegrationTestBase
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.kotlin.atMost
import org.awaitility.kotlin.await
import org.awaitility.kotlin.untilNotNull
import org.awaitility.kotlin.untilAsserted
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.test.context.ActiveProfiles
import java.math.BigDecimal
import java.time.Duration

@ActiveProfiles("test", "outbox")
class OutboxIntegrationTest : IntegrationTestBase() {

    @Autowired
    lateinit var orderService: OrderService

    @Autowired
    lateinit var outboxRepository: OutboxRepository

    @Autowired
    lateinit var pointRewardRepository: PointRewardRepository

    @Test
    @DisplayName("아웃박스 패턴: 주문과 아웃박스 엔트리가 동일 트랜잭션에 저장된다")
    fun outboxSameTransaction() {
        orderService.createOrder(
            CreateOrderRequest(userId = 1L, productName = "아웃박스 상품", amount = BigDecimal("10000"))
        )

        val entries = outboxRepository.findAll()
        assertThat(entries).isNotEmpty
        assertThat(entries[0].messageType).isEqualTo("ORDER_CREATED")
        assertThat(entries[0].status).isEqualTo(OutboxStatus.WAITING)
    }

    @Test
    @DisplayName("아웃박스 패턴: Relay가 메시지를 발행하고 Consumer가 포인트를 지급한다")
    fun outboxRelayAndConsume() {
        val order = orderService.createOrder(
            CreateOrderRequest(userId = 1L, productName = "릴레이 상품", amount = BigDecimal("25000"))
        )

        await atMost Duration.ofSeconds(15) untilNotNull {
            pointRewardRepository.findByOrderId(order.id)
        }

        val reward = pointRewardRepository.findByOrderId(order.id)!!
        assertThat(reward.amount).isEqualByComparingTo(BigDecimal("25000"))

        await atMost Duration.ofSeconds(5) untilAsserted {
            val entry = outboxRepository.findAll().first()
            assertThat(entry.status).isEqualTo(OutboxStatus.SENT)
        }
    }

    @Test
    @DisplayName("아웃박스 패턴: failCount가 maxFailCount 이상이면 SKIPPED 처리된다")
    fun outboxSkipAfterMaxFail() {
        // failCount를 테스트 환경의 max(3)에 도달한 엔트리를 직접 삽입
        val entry = outboxRepository.save(
            OutboxEntry(
                messageType = "ORDER_CREATED",
                payload = """{"orderId":999,"userId":1,"amount":5000}""",
                failCount = 3
            )
        )

        // Relay가 다음 poll에서 이 엔트리를 SKIPPED 처리
        await atMost Duration.ofSeconds(10) untilAsserted {
            val updated = outboxRepository.findById(entry.id).get()
            assertThat(updated.status).isEqualTo(OutboxStatus.SKIPPED)
        }
    }
}
