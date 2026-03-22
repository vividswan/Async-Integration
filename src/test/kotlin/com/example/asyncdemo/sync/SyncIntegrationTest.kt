package com.example.asyncdemo.sync

import com.example.asyncdemo.order.repository.OrderRepository
import com.example.asyncdemo.order.service.CreateOrderRequest
import com.example.asyncdemo.order.service.OrderService
import com.example.asyncdemo.point.repository.PointRewardRepository
import com.example.asyncdemo.point.service.PointServiceException
import com.example.asyncdemo.support.IntegrationTestBase
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.test.context.ActiveProfiles
import java.math.BigDecimal
import java.time.Duration

@ActiveProfiles("test", "sync")
class SyncIntegrationTest : IntegrationTestBase() {

    @Autowired
    lateinit var orderService: OrderService

    @Autowired
    lateinit var orderRepository: OrderRepository

    @Autowired
    lateinit var pointRewardRepository: PointRewardRepository

    @Test
    @DisplayName("동기 방식: 주문 생성 시 포인트가 즉시 지급된다")
    fun syncOrderCreation() {
        val order = orderService.createOrder(
            CreateOrderRequest(userId = 1L, productName = "테스트 상품", amount = BigDecimal("10000"))
        )

        val reward = pointRewardRepository.findByOrderId(order.id)
        assertThat(reward).isNotNull
        assertThat(reward!!.amount).isEqualByComparingTo(BigDecimal("10000"))
    }

    @Test
    @DisplayName("동기 방식: 포인트 서비스 장애 시 주문도 함께 롤백된다 (강한 일관성)")
    fun syncRollbackOnFailure() {
        pointService.shouldFail = true

        assertThatThrownBy {
            orderService.createOrder(
                CreateOrderRequest(userId = 1L, productName = "실패 상품", amount = BigDecimal("5000"))
            )
        }.isInstanceOf(PointServiceException::class.java)

        // 포인트 미지급 확인
        val rewards = pointRewardRepository.findAll()
        assertThat(rewards).isEmpty()

        // 주문도 롤백됐는지 확인 — 같은 트랜잭션이므로 둘 다 원자적으로 사라져야 함
        val orders = orderRepository.findAll()
        assertThat(orders).isEmpty()
    }

    @Test
    @DisplayName("동기 방식: 포인트 서비스 지연이 주문 응답 시간에 직접 영향을 준다")
    fun syncDelayAffectsResponseTime() {
        pointService.artificialDelay = Duration.ofMillis(500)

        val start = System.currentTimeMillis()
        orderService.createOrder(
            CreateOrderRequest(userId = 1L, productName = "지연 상품", amount = BigDecimal("3000"))
        )
        val elapsed = System.currentTimeMillis() - start

        println("""
            |┌─────────────────────────────────────────────────┐
            |│  [증명] 동기 방식: 포인트 지연 → 주문 응답 지연  │
            |│  설정 지연      : 500ms                          │
            |│  실제 응답 시간 : ${elapsed}ms                        │
            |│  결론: 포인트 서비스가 느리면 주문도 느려진다    │
            |└─────────────────────────────────────────────────┘
        """.trimMargin())

        assertThat(elapsed).isGreaterThanOrEqualTo(500)
    }
}
