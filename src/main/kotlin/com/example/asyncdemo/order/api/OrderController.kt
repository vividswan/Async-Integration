package com.example.asyncdemo.order.api

import com.example.asyncdemo.order.domain.Order
import com.example.asyncdemo.order.service.CreateOrderRequest
import com.example.asyncdemo.order.service.OrderService
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.*

@RestController
@RequestMapping("/api/orders")
class OrderController(
    private val orderService: OrderService
) {
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    fun createOrder(@RequestBody request: CreateOrderRequest): OrderResponse {
        val order = orderService.createOrder(request)
        return OrderResponse(
            orderId = order.id,
            userId = order.userId,
            productName = order.productName,
            amount = order.amount,
            status = order.status.name
        )
    }
}

data class OrderResponse(
    val orderId: Long,
    val userId: Long,
    val productName: String,
    val amount: java.math.BigDecimal,
    val status: String
)
