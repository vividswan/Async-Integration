# Async Integration Demo

**Chapter 5 — "비동기 연동, 언제 어떻게 써야 할까"**

동일한 비즈니스 로직 **(주문 생성 → 포인트 지급)** 을 4가지 연동 패턴으로 구현하고,
**통합 테스트로 각 패턴의 특성을 코드로 직접 증명**하는 프로젝트입니다.

---

## 핵심 질문

> 포인트 서비스가 **느리거나 장애**가 나면, 주문은 어떻게 되어야 하는가?

각 패턴은 이 하나의 질문에 서로 다른 방식으로 답합니다.

---

## 아키텍처

```
OrderService ──▶ PointRewardStrategy (interface)
                      │
        ┌─────────────┼──────────────────┬──────────────────┐
        ▼             ▼                  ▼                   ▼
  SyncStrategy   AsyncStrategy     KafkaStrategy      OutboxStrategy
  (직접 호출)    (스레드 위임)      (Kafka 발행)       (Outbox 저장)
                                        │                   │
                                        ▼              OutboxRelay
                                 PointRewardConsumer   (Scheduled)
                                        │                   │
                                        └─────┬─────────────┘
                                              ▼
                                         PointService
```

- **Strategy 패턴**: `@Profile`로 런타임 패턴 전환, `OrderService`는 코드 변경 없음
- **멱등성 보장**: `point_rewards.order_id`에 UNIQUE KEY — 중복 메시지가 와도 DB 레벨에서 차단
- **테스트 제어**: `PointService`의 `@Volatile` 플래그로 지연·장애를 테스트에서 주입

---

## 패턴별 상세 증명

---

### 1. Sync (동기 연동)

#### 구현 코드

```kotlin
// SyncPointRewardStrategy.kt
@Profile("sync")
@Component
class SyncPointRewardStrategy(
    private val pointService: PointService
) : PointRewardStrategy {

    override fun rewardPoint(order: Order) {
        log.info("[Sync] 동기 방식으로 포인트 지급 호출: orderId={}", order.id)
        pointService.givePoint(order.id, order.userId, order.amount)  // 호출자 스레드에서 직접 실행
    }
}
```

`OrderService.createOrder()`는 `@Transactional` 안에서 주문 저장 → `rewardPoint()` 호출을 순서대로 수행한다. 포인트 지급이 끝나야 응답이 반환된다.

---

#### 테스트 1 — 포인트 지연이 주문 응답 시간에 직접 영향을 준다

```kotlin
// SyncIntegrationTest.kt
pointService.artificialDelay = Duration.ofMillis(500)  // 포인트 서비스에 500ms 지연 주입

val start = System.currentTimeMillis()
orderService.createOrder(...)
val elapsed = System.currentTimeMillis() - start

assertThat(elapsed).isGreaterThanOrEqualTo(500)  // 주문 응답 = 포인트 완료 대기 시간 이상
```

**결과** — 테스트 실행 시 콘솔 출력:
```
┌─────────────────────────────────────────────────┐
│  [증명] 동기 방식: 포인트 지연 → 주문 응답 지연  │
│  설정 지연      : 500ms                          │
│  실제 응답 시간 : 608ms                          │
│  결론: 포인트 서비스가 느리면 주문도 느려진다    │
└─────────────────────────────────────────────────┘
```

---

#### 테스트 2 — 포인트 장애 시 주문도 함께 롤백된다 (강한 일관성)

```kotlin
// SyncIntegrationTest.kt
pointService.shouldFail = true  // 포인트 서비스 장애 주입

assertThatThrownBy {
    orderService.createOrder(...)
}.isInstanceOf(PointServiceException::class.java)

assertThat(pointRewardRepository.findAll()).isEmpty()  // 포인트 미지급 확인
assertThat(orderRepository.findAll()).isEmpty()         // 주문도 롤백 확인
```

`OrderService.createOrder()`가 `@Transactional`이므로, 포인트 지급에서 예외가 발생하면 주문 저장도 함께 롤백된다. 두 테이블 모두 비어 있음을 assert.

---

#### 테스트 3 — 주문 생성 직후 포인트가 즉시 조회된다

```kotlin
// SyncIntegrationTest.kt
val order = orderService.createOrder(...)

val reward = pointRewardRepository.findByOrderId(order.id)
assertThat(reward).isNotNull                                         // 대기 없이 즉시 조회 가능
assertThat(reward!!.amount).isEqualByComparingTo(BigDecimal("10000"))
```

동기 방식이므로 `createOrder()` 반환 시점에 포인트 지급이 이미 완료되어 있다.

**핵심 트레이드오프**: 일관성은 가장 강하지만, 포인트 서비스가 병목이 된다.

---

### 2. Async Thread (별도 스레드 비동기)

#### 구현 코드

```kotlin
// AsyncPointRewardStrategy.kt
@Profile("async")
@Component
class AsyncPointRewardStrategy(
    private val pointService: PointService,
    private val pointRewardExecutor: ThreadPoolTaskExecutor  // core=5, max=50, queue=100
) : PointRewardStrategy {

    override fun rewardPoint(order: Order) {
        log.info("[Async] 별도 스레드로 포인트 지급 요청: orderId={}", order.id)
        pointRewardExecutor.submit {
            try {
                pointService.givePoint(order.id, order.userId, order.amount)
            } catch (e: Exception) {
                log.error("[Async] 포인트 지급 실패 (별도 스레드): orderId={}", order.id)
                // 실패해도 호출자에게 전파되지 않는다 — 재처리 방법 없음
            }
        }
        // submit() 직후 즉시 반환 — 포인트 완료를 기다리지 않는다
    }
}
```

---

#### 테스트 1 — 주문은 즉시 반환되고 포인트는 비동기로 지급된다

```kotlin
// AsyncIntegrationTest.kt
pointService.artificialDelay = Duration.ofMillis(500)  // 포인트 서비스에 500ms 지연 주입

val start = System.currentTimeMillis()
val order = orderService.createOrder(...)
val elapsed = System.currentTimeMillis() - start  // 포인트 완료 전에 이미 반환됨

await atMost Duration.ofSeconds(5) untilNotNull {  // 포인트는 비동기로 나중에 지급됨
    pointRewardRepository.findByOrderId(order.id)
}
val totalElapsed = System.currentTimeMillis() - start

assertThat(elapsed).isLessThan(400)  // 주문 응답: 500ms 지연 영향 없이 400ms 미만
```

**결과** — 테스트 실행 시 콘솔 출력:
```
┌──────────────────────────────────────────────────────┐
│  [증명] 비동기 방식: 포인트 지연과 주문 응답 분리     │
│  설정 지연         : 500ms                            │
│  주문 응답 시간    : 12ms  (← 500ms 미만이어야 함)    │
│  포인트 지급 완료  : 521ms 후 (비동기로 처리됨)       │
│  결론: 주문은 즉시, 포인트는 나중에                   │
└──────────────────────────────────────────────────────┘
```

---

#### 테스트 2 — 포인트 장애 시 주문은 살아있다 (부분 실패)

```kotlin
// AsyncIntegrationTest.kt
pointService.shouldFail = true  // 포인트 서비스 장애 주입

val order = orderService.createOrder(...)  // 주문은 정상 저장

assertThat(orderRepository.findById(order.id)).isPresent  // 주문 존재

Thread.sleep(1000)  // 비동기 처리 충분히 대기
assertThat(pointRewardRepository.findByOrderId(order.id)).isNull()  // 포인트 미지급
```

별도 스레드에서 예외가 발생해도 주문 트랜잭션에는 영향이 없다.
단, **포인트 지급 실패를 감지하고 재처리할 방법이 없다** — 이것이 이 패턴의 한계다.

**핵심 트레이드오프**: 응답은 빨라지지만, 포인트 지급 실패 시 재처리 방법이 없다.

---

### 3. Kafka (메시지 시스템)

#### 구현 코드

```kotlin
// KafkaPointRewardStrategy.kt — Producer
@Profile("kafka")
@Component
class KafkaPointRewardStrategy(
    private val kafkaTemplate: KafkaTemplate<String, PointRewardMessage>,
    @Value("\${app.kafka.topic}") private val topic: String
) : PointRewardStrategy {

    override fun rewardPoint(order: Order) {
        val message = PointRewardMessage(orderId = order.id, userId = order.userId, amount = order.amount)
        kafkaTemplate.send(topic, order.id.toString(), message)  // fire-and-forget
        // DB 커밋과 Kafka 발행은 별개 — 여기서 앱이 죽으면 메시지 유실 가능
    }
}

// PointRewardConsumer.kt — Consumer
@Profile("kafka", "outbox")
@Component
class PointRewardConsumer(private val pointService: PointService) {

    @KafkaListener(topics = ["\${app.kafka.topic}"], groupId = "point-reward-group")
    fun consume(message: PointRewardMessage) {
        pointService.givePoint(message.orderId, message.userId, message.amount)
    }
}
```

---

#### 테스트 1 — 메시지를 통해 포인트가 결국 지급된다 (최종 일관성)

```kotlin
// KafkaIntegrationTest.kt
val order = orderService.createOrder(...)  // Kafka 메시지 발행

await atMost Duration.ofSeconds(10) untilNotNull {  // Consumer가 처리할 때까지 대기
    pointRewardRepository.findByOrderId(order.id)
}

val reward = pointRewardRepository.findByOrderId(order.id)!!
assertThat(reward.amount).isEqualByComparingTo(BigDecimal("15000"))  // 결국 지급 완료
assertThat(reward.userId).isEqualTo(1L)
```

즉시 조회가 아니라 `await`(최대 10초)로 대기 — 메시지 전달·소비 시간이 있기 때문이다.

---

#### 테스트 2 — 중복 메시지가 와도 포인트는 단 1번만 지급된다 (멱등 소비자)

```kotlin
// KafkaIntegrationTest.kt
val order = orderService.createOrder(...)

await atMost Duration.ofSeconds(10) untilNotNull {  // 첫 번째 처리 완료 대기
    pointRewardRepository.findByOrderId(order.id)
}

// 동일 orderId로 메시지 재발행 (네트워크 재전송, 컨슈머 재시작 등 시뮬레이션)
kafkaTemplate.send(topic, order.id.toString(),
    PointRewardMessage(orderId = order.id, userId = 1L, amount = BigDecimal("20000")))

Thread.sleep(2000)  // 중복 메시지 처리 시간 대기

val rewardsForOrder = pointRewardRepository.findAll().filter { it.orderId == order.id }
assertThat(rewardsForOrder).hasSize(1)  // 중복 처리에도 1건만 존재
```

멱등성은 `PointService.givePoint()` 내부에서 보장된다:

```kotlin
// PointService.kt
fun givePoint(orderId: Long, ...) {
    if (pointRewardRepository.findByOrderId(orderId) != null) {
        log.info("[Point] 이미 처리된 주문 (멱등성 보장): orderId={}", orderId)
        return  // 중복 처리 건너뜀
    }
    pointRewardRepository.save(PointReward(...))
    // DB 레벨에서도 UNIQUE KEY uk_order_id 로 이중 보호
}
```

**핵심 트레이드오프**: 재처리가 가능하지만, DB 커밋과 Kafka 발행이 원자적이지 않아 메시지 유실 위험이 있다.

---

### 4. Outbox (트랜잭션 아웃박스 패턴)

#### Kafka 패턴의 문제점

```
[문제 1] DB 커밋 후 Kafka 발행 실패
  1. DB 트랜잭션 커밋 성공
  2. Kafka 발행 실패 (브로커 다운 등)
  → 주문은 있는데 포인트 메시지 유실

[문제 2] Kafka 발행 후 DB 롤백
  1. Kafka 메시지 발행 성공
  2. DB 트랜잭션 롤백
  → 메시지는 갔는데 주문이 없음 (유령 메시지)
```

#### 구현 코드

```kotlin
// OutboxPointRewardStrategy.kt — 주문과 같은 트랜잭션에서 메시지 예약
@Profile("outbox")
@Component
class OutboxPointRewardStrategy(
    private val outboxRepository: OutboxRepository,
    private val objectMapper: ObjectMapper
) : PointRewardStrategy {

    override fun rewardPoint(order: Order) {
        val payload = objectMapper.writeValueAsString(
            PointRewardMessage(orderId = order.id, userId = order.userId, amount = order.amount)
        )
        outboxRepository.save(OutboxEntry(messageType = "ORDER_CREATED", payload = payload))
        // Kafka 발행이 아니라 outbox 테이블에 저장 — OrderService 트랜잭션 범위 안
    }
}

// OutboxRelay.kt — 별도 스케줄러가 주기적으로 폴링하여 Kafka 발행
@Scheduled(fixedRateString = "\${app.outbox.relay.fixed-rate:1000}")
@Transactional
fun pollAndPublish() {
    val entries = outboxRepository.findByStatusOrderByIdAsc(OutboxStatus.WAITING)

    for (entry in entries) {
        if (entry.failCount >= maxFailCount) {   // 최대 실패 횟수 초과 시 포기
            entry.status = OutboxStatus.SKIPPED
            continue
        }
        try {
            val message = objectMapper.readValue(entry.payload, PointRewardMessage::class.java)
            kafkaTemplate.send(topic, message.orderId.toString(), message).get()
            entry.status = OutboxStatus.SENT
        } catch (e: Exception) {
            entry.failCount++                    // 실패 시 카운트 증가 후 다음 폴링에 재시도
        }
    }
}
```

---

#### 테스트 1 — 주문과 아웃박스 엔트리가 동일 트랜잭션에 저장된다

```kotlin
// OutboxIntegrationTest.kt
orderService.createOrder(...)  // OrderService @Transactional: 주문 저장 + Outbox 저장 한 번에

val entries = outboxRepository.findAll()
assertThat(entries).isNotEmpty
assertThat(entries[0].messageType).isEqualTo("ORDER_CREATED")
assertThat(entries[0].status).isEqualTo(OutboxStatus.WAITING)  // 발행 전 WAITING 상태
```

`OrderService`의 `@Transactional` 경계 안에서 주문과 Outbox 엔트리가 함께 저장된다.
주문이 롤백되면 Outbox 엔트리도 함께 롤백 — 구조적으로 메시지 유실이 불가능하다.

---

#### 테스트 2 — Relay → Kafka → Consumer 전체 플로우 동작

```kotlin
// OutboxIntegrationTest.kt
val order = orderService.createOrder(...)
// → orders 테이블에 주문 저장
// → outbox 테이블에 WAITING 엔트리 저장 (같은 트랜잭션)
// → Relay가 500ms마다 폴링하여 Kafka 발행
// → Consumer가 수신하여 PointService.givePoint() 호출

await atMost Duration.ofSeconds(15) untilNotNull {  // Relay 폴링 + Kafka 처리 시간 대기
    pointRewardRepository.findByOrderId(order.id)
}

val reward = pointRewardRepository.findByOrderId(order.id)!!
assertThat(reward.amount).isEqualByComparingTo(BigDecimal("25000"))  // 포인트 지급 완료

await atMost Duration.ofSeconds(5) untilAsserted {
    val entry = outboxRepository.findAll().first()
    assertThat(entry.status).isEqualTo(OutboxStatus.SENT)  // 발행 완료 후 SENT로 전환
}
```

---

#### 테스트 3 — 최대 실패 횟수 초과 메시지는 SKIPPED 처리된다

```kotlin
// OutboxIntegrationTest.kt
// Kafka 발행이 계속 실패했다고 가정한 엔트리를 직접 삽입
val entry = outboxRepository.save(
    OutboxEntry(
        messageType = "ORDER_CREATED",
        payload = """{"orderId":999,"userId":1,"amount":5000}""",
        failCount = 3  // max-fail-count: 3 (application-test.yml 설정값)
    )
)

await atMost Duration.ofSeconds(10) untilAsserted {
    val updated = outboxRepository.findById(entry.id).get()
    assertThat(updated.status).isEqualTo(OutboxStatus.SKIPPED)  // 무한 재시도 방지
}
```

Relay가 다음 폴링에서 `failCount(3) >= maxFailCount(3)` 조건을 만족하면 SKIPPED로 전환한다.

**핵심 트레이드오프**: 메시지 유실이 구조적으로 불가능하지만, 구현 복잡도가 가장 높다.

---

## 패턴 비교 요약

| 패턴 | 응답 속도 | 포인트 지연이 주문 응답에 영향? | 포인트 장애 시 주문은? | 메시지 유실 위험 | 복잡도 |
|------|----------|-------------------------------|----------------------|----------------|--------|
| **Sync** | 느림 | O (직접 영향) | 함께 롤백 | 없음 | 낮음 |
| **Async Thread** | 빠름 | X | 주문 유지 | 있음 (앱 종료·큐 오버플로우 시) | 낮음 |
| **Kafka** | 빠름 | X | 주문 유지 | 있음 (DB 커밋 후 발행 실패 가능) | 중간 |
| **Outbox** | 빠름 | X | 주문 유지 | **없음** (같은 트랜잭션에 저장) | 높음 |

---

## 실행 방법

### 사전 요구사항

- Java 21
- Docker / Docker Compose

### 테스트 실행

```bash
./gradlew test
```

**Docker 컨테이너는 자동으로 관리됩니다.** 테스트 시작 시 `docker compose up -d --wait`으로 MySQL·Kafka를 기동하고, 테스트 종료 후 `docker compose down --volumes`로 정리합니다. 별도로 `docker-compose up`을 실행할 필요가 없습니다.

IntelliJ에서 테스트 클래스의 실행 버튼을 눌러도 동일하게 동작합니다.

> Kafka·MySQL 헬스체크 대기 포함 시 첫 실행에 약 30초, 이후 전체 테스트 완료까지 1~2분 소요됩니다.

### 애플리케이션 직접 실행 (선택)

애플리케이션을 `bootRun`으로 실행할 때는 인프라를 먼저 수동으로 기동해야 합니다.

```bash
# 인프라 시작
docker-compose up -d

# Sync 모드
SPRING_PROFILES_ACTIVE=sync ./gradlew bootRun

# Async 모드
SPRING_PROFILES_ACTIVE=async ./gradlew bootRun

# Kafka 모드
SPRING_PROFILES_ACTIVE=kafka ./gradlew bootRun

# Outbox 모드
SPRING_PROFILES_ACTIVE=outbox ./gradlew bootRun
```

### API 호출

```bash
curl -X POST http://localhost:8080/api/orders \
  -H "Content-Type: application/json" \
  -d '{"userId": 1, "productName": "테스트 상품", "amount": 10000}'
```

### 인프라 종료

```bash
docker-compose down -v
```

---

## 프로젝트 구조

```
src/main/kotlin/com/example/asyncdemo/
├── integration/
│   ├── PointRewardStrategy.kt              # Strategy 인터페이스
│   ├── sync/SyncPointRewardStrategy.kt     # @Profile("sync") — 동기 직접 호출
│   ├── async/
│   │   ├── AsyncConfig.kt                 # ThreadPoolTaskExecutor 설정
│   │   └── AsyncPointRewardStrategy.kt    # @Profile("async") — 스레드 풀 위임
│   ├── kafka/
│   │   ├── KafkaPointRewardStrategy.kt    # @Profile("kafka") — Kafka 발행
│   │   ├── PointRewardConsumer.kt         # @KafkaListener — 메시지 소비
│   │   └── PointRewardMessage.kt
│   └── outbox/
│       ├── OutboxEntry.kt                 # JPA Entity (WAITING → SENT / SKIPPED)
│       ├── OutboxPointRewardStrategy.kt   # @Profile("outbox") — Outbox 저장
│       ├── OutboxRelay.kt                 # @Scheduled 폴링 → Kafka 발행
│       └── OutboxRepository.kt
├── order/                                 # 주문 도메인 (4가지 패턴에서 변경 없음)
└── point/
    └── service/PointService.kt            # @Volatile flags — 테스트에서 지연·장애 주입

src/test/kotlin/com/example/asyncdemo/
├── support/
│   ├── IntegrationTestBase.kt             # @ExtendWith(DockerComposeExtension) + DB 클린업
│   └── DockerComposeExtension.kt          # 테스트 시작/종료 시 docker compose 자동 관리
├── sync/SyncIntegrationTest.kt            # 강한 일관성 + 응답 지연 증명
├── async/AsyncIntegrationTest.kt          # 응답 분리 + 부분 실패 증명
├── kafka/KafkaIntegrationTest.kt          # 최종 일관성 + 멱등성 증명
└── outbox/OutboxIntegrationTest.kt        # 트랜잭션 원자성 + 유실 방지 증명
```

---

## 기술 스택

- Kotlin 1.9.25 / Java 21
- Spring Boot 3.4.4
- Spring Data JPA + MySQL 8.0
- Spring Kafka + Confluent Kafka 7.6.0
- Flyway (DB 스키마 버전 관리)
- Awaitility 4.2.2 (비동기 테스트 assertion)
- Docker Compose (MySQL, Kafka, Zookeeper)
