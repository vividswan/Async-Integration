package com.example.asyncdemo.integration.outbox

import org.springframework.data.jpa.repository.JpaRepository

interface OutboxRepository : JpaRepository<OutboxEntry, Long> {
    fun findByStatusOrderByIdAsc(status: OutboxStatus): List<OutboxEntry>
}
