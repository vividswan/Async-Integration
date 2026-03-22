package com.example.asyncdemo.integration.kafka

import java.math.BigDecimal

data class PointRewardMessage(
    val orderId: Long = 0,
    val userId: Long = 0,
    val amount: BigDecimal = BigDecimal.ZERO
)
