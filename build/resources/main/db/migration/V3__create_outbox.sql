CREATE TABLE outbox (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    occurred_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    message_type VARCHAR(100) NOT NULL,
    payload TEXT NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'WAITING',
    processed_at TIMESTAMP NULL,
    fail_count INT NOT NULL DEFAULT 0,
    INDEX idx_status (status)
);
