package com.example.asyncdemo.async

import com.example.asyncdemo.order.repository.OrderRepository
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
import org.springframework.test.context.ActiveProfiles
import java.math.BigDecimal
import java.time.Duration

@ActiveProfiles("test", "async")
class AsyncIntegrationTest : IntegrationTestBase() {

    @Autowired
    lateinit var orderService: OrderService

    @Autowired
    lateinit var orderRepository: OrderRepository

    @Autowired
    lateinit var pointRewardRepository: PointRewardRepository

    @Test
    @DisplayName("비동기 방식: 주문은 즉시 반환되고 포인트는 비동기로 지급된다")
    fun asyncOrderReturnsImmediately() {
        pointService.artificialDelay = Duration.ofMillis(500)

        val start = System.currentTimeMillis()
        val order = orderService.createOrder(
            CreateOrderRequest(userId = 1L, productName = "비동기 상품", amount = BigDecimal("10000"))
        )
        val elapsed = System.currentTimeMillis() - start

        // 포인트는 비동기로 나중에 지급됨
        await atMost Duration.ofSeconds(5) untilNotNull {
            pointRewardRepository.findByOrderId(order.id)
        }
        val totalElapsed = System.currentTimeMillis() - start

        println("""
            |┌──────────────────────────────────────────────────────┐
            |│  [증명] 비동기 방식: 포인트 지연과 주문 응답 분리     │
            |│  설정 지연         : 500ms                            │
            |│  주문 응답 시간    : ${elapsed}ms (← 500ms 미만이어야 함)    │
            |│  포인트 지급 완료  : ${totalElapsed}ms 후 (비동기로 처리됨)     │
            |│  결론: 주문은 즉시, 포인트는 나중에                   │
            |└──────────────────────────────────────────────────────┘
        """.trimMargin())

        // 주문 응답은 포인트 지연 영향 없이 빠르게 반환
        assertThat(elapsed).isLessThan(400)
    }

    @Test
    @DisplayName("비동기 방식: 포인트 서비스 장애 시 주문은 유지된다 (부분 실패)")
    fun asyncPartialFailure() {
        pointService.shouldFail = true

        val order = orderService.createOrder(
            CreateOrderRequest(userId = 1L, productName = "부분실패 상품", amount = BigDecimal("5000"))
        )

        // 주문은 정상적으로 존재
        val savedOrder = orderRepository.findById(order.id)
        assertThat(savedOrder).isPresent

        // 잠시 대기 후 포인트가 지급되지 않았는지 확인
        Thread.sleep(1000)
        val reward = pointRewardRepository.findByOrderId(order.id)
        assertThat(reward).isNull()
    }
}
