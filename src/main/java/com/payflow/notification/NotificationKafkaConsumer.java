package com.payflow.notification;

import com.payflow.service.NotificationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
@ConditionalOnProperty(name = "payflow.kafka.enabled", havingValue = "true", matchIfMissing = true)
public class NotificationKafkaConsumer {

    private static final Logger log = LoggerFactory.getLogger(NotificationKafkaConsumer.class);

    private final NotificationService notificationService;
    private final ObjectMapper objectMapper;

    public NotificationKafkaConsumer(NotificationService notificationService, ObjectMapper objectMapper) {
        this.notificationService = notificationService;
        this.objectMapper = objectMapper;
    }

    @KafkaListener(
            topics = "${payflow.kafka.transactions-topic:payflow.transactions}",
            groupId = "${payflow.kafka.notification-group:payflow-notifications}"
    )
    public void consume(String payload) {
        TransactionCompletedEvent event = objectMapper.readValue(payload, TransactionCompletedEvent.class);
        log.debug("Processing notification event {} ({})", event.referenceId(), event.transactionType());
        notificationService.recordFromEvent(event);
    }
}
