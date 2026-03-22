package com.example.asyncdemo.point.repository

import com.example.asyncdemo.point.domain.PointReward
import org.springframework.data.jpa.repository.JpaRepository

interface PointRewardRepository : JpaRepository<PointReward, Long> {
    fun findByOrderId(orderId: Long): PointReward?
}
