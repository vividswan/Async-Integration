package com.example.asyncdemo.integration.outbox

import com.example.asyncdemo.integration.kafka.PointRewardMessage
import com.fasterxml.jackson.databind.ObjectMapper
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Profile
import org.springframework.kafka.core.KafkaTemplate
import org.springframework.scheduling.annotation.EnableScheduling
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime

@Profile("outbox")
@Component
@EnableScheduling
class OutboxRelay(
    private val outboxRepository: OutboxRepository,
    private val kafkaTemplate: KafkaTemplate<String, PointRewardMessage>,
    private val objectMapper: ObjectMapper,
    @Value("\${app.kafka.topic}") private val topic: String,
    @Value("\${app.outbox.relay.max-fail-count:5}") private val maxFailCount: Int
) {
    private val log = LoggerFactory.getLogger(javaClass)

    @Scheduled(fixedRateString = "\${app.outbox.relay.fixed-rate:1000}")
    @Transactional
    fun pollAndPublish() {
        val entries = outboxRepository.findByStatusOrderByIdAsc(OutboxStatus.WAITING)
        if (entries.isEmpty()) return

        log.info("[OutboxRelay] 미전송 메시지 {}건 조회", entries.size)

        for (entry in entries) {
            if (entry.failCount >= maxFailCount) {
                entry.status = OutboxStatus.SKIPPED
                entry.processedAt = LocalDateTime.now()
                log.warn("[OutboxRelay] 최대 실패 횟수 초과, SKIPPED 처리: id={}", entry.id)
                continue
            }

            try {
                val message = objectMapper.readValue(entry.payload, PointRewardMessage::class.java)
                kafkaTemplate.send(topic, message.orderId.toString(), message).get()
                entry.status = OutboxStatus.SENT
                entry.processedAt = LocalDateTime.now()
                log.info("[OutboxRelay] 메시지 전송 완료: id={}, orderId={}", entry.id, message.orderId)
            } catch (e: Exception) {
                entry.failCount++
                log.error("[OutboxRelay] 메시지 전송 실패: id={}, failCount={}, error={}", entry.id, entry.failCount, e.message)
            }
        }
    }
}
