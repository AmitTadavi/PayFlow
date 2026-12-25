package com.payflow.notification;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "payflow.kafka.enabled", havingValue = "false")
public class NoOpTransactionEventPublisher implements TransactionEventPublisher {

    @Override
    public void publish(TransactionCompletedEvent event) {
        // Intentionally empty when Kafka is disabled (e.g., isolated H2 test profile).
    }
}
