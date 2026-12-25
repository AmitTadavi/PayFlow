CREATE TABLE notifications (
    id                       BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id                  BIGINT       NOT NULL,
    transaction_reference_id VARCHAR(36)  NOT NULL,
    event_type               VARCHAR(40)  NOT NULL,
    title                    VARCHAR(120) NOT NULL,
    message                  VARCHAR(500) NOT NULL,
    is_read                  BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at               TIMESTAMP(6) NOT NULL,
    CONSTRAINT uk_notifications_dedup UNIQUE (user_id, transaction_reference_id, event_type),
    CONSTRAINT fk_notifications_user FOREIGN KEY (user_id) REFERENCES users (id)
);

CREATE INDEX idx_notifications_user_created ON notifications (user_id, created_at);
