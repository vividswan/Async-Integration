package com.example.asyncdemo.integration

import com.example.asyncdemo.order.domain.Order

interface PointRewardStrategy {
    fun rewardPoint(order: Order)
}
