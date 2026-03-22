package com.example.asyncdemo.integration.outbox

import jakarta.persistence.*
import java.time.LocalDateTime

@Entity
@Table(name = "outbox")
class OutboxEntry(
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long = 0,

    @Column(nullable = false)
    val occurredAt: LocalDateTime = LocalDateTime.now(),

    @Column(nullable = false, length = 100)
    val messageType: String,

    @Column(nullable = false, columnDefinition = "TEXT")
    val payload: String,

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    var status: OutboxStatus = OutboxStatus.WAITING,

    var processedAt: LocalDateTime? = null,

    @Column(nullable = false)
    var failCount: Int = 0
)

enum class OutboxStatus {
    WAITING, SENT, SKIPPED
}
