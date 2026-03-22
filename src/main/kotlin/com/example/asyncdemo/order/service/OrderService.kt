package com.example.asyncdemo.order.service

import com.example.asyncdemo.integration.PointRewardStrategy
import com.example.asyncdemo.order.domain.Order
import com.example.asyncdemo.order.repository.OrderRepository
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.math.BigDecimal

data class CreateOrderRequest(
    val userId: Long,
    val productName: String,
    val amount: BigDecimal
)

@Service
class OrderService(
    private val orderRepository: OrderRepository,
    private val pointRewardStrategy: PointRewardStrategy
) {
    private val log = LoggerFactory.getLogger(javaClass)

    @Transactional
    fun createOrder(request: CreateOrderRequest): Order {
        val order = Order(
            userId = request.userId,
            productName = request.productName,
            amount = request.amount
        )
        val saved = orderRepository.save(order)
        log.info("[Order] 주문 생성 완료: orderId={}, strategy={}", saved.id, pointRewardStrategy.javaClass.simpleName)

        pointRewardStrategy.rewardPoint(saved)

        return saved
    }
}
