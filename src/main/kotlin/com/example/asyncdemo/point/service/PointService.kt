package com.example.asyncdemo.point.service

import com.example.asyncdemo.point.domain.PointReward
import com.example.asyncdemo.point.repository.PointRewardRepository
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.math.BigDecimal
import java.time.Duration

@Service
class PointService(
    private val pointRewardRepository: PointRewardRepository
) {
    private val log = LoggerFactory.getLogger(javaClass)

    @Volatile
    var artificialDelay: Duration = Duration.ZERO

    @Volatile
    var shouldFail: Boolean = false

    @Transactional
    fun givePoint(orderId: Long, userId: Long, amount: BigDecimal) {
        if (artificialDelay > Duration.ZERO) {
            log.info("[Point] 인위적 지연 {}ms 적용 중...", artificialDelay.toMillis())
            Thread.sleep(artificialDelay.toMillis())
        }
        if (shouldFail) {
            log.error("[Point] 인위적 장애 발생! orderId={}", orderId)
            throw PointServiceException("포인트 서비스 장애 시뮬레이션")
        }

        if (pointRewardRepository.findByOrderId(orderId) != null) {
            log.info("[Point] 이미 처리된 주문 (멱등성 보장): orderId={}", orderId)
            return
        }

        pointRewardRepository.save(
            PointReward(orderId = orderId, userId = userId, amount = amount)
        )
        log.info("[Point] 포인트 지급 완료: orderId={}, amount={}", orderId, amount)
    }

    fun reset() {
        artificialDelay = Duration.ZERO
        shouldFail = false
    }
}

class PointServiceException(message: String) : RuntimeException(message)
