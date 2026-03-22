package com.example.asyncdemo.order.repository

import com.example.asyncdemo.order.domain.Order
import org.springframework.data.jpa.repository.JpaRepository

interface OrderRepository : JpaRepository<Order, Long>
