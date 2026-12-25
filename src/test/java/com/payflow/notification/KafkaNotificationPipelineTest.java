package com.payflow.notification;

import com.payflow.service.NotificationService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.core.KafkaTemplate;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class KafkaNotificationPipelineTest {

    @Mock
    private KafkaTemplate<String, String> kafkaTemplate;

    @Mock
    private NotificationService notificationService;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void publisherSendsJsonEventKeyedByReferenceIdAndConsumerParsesIt() {
        KafkaTransactionEventPublisher publisher =
                new KafkaTransactionEventPublisher(kafkaTemplate, objectMapper, "payflow.transactions");
        NotificationKafkaConsumer consumer =
                new NotificationKafkaConsumer(notificationService, objectMapper);

        when(kafkaTemplate.send(eq("payflow.transactions"), eq("ref-123"), anyString()))
                .thenReturn(CompletableFuture.completedFuture(null));

        TransactionCompletedEvent event = new TransactionCompletedEvent(
                "ref-123",
                "TRANSFER",
                new BigDecimal("250.0000"),
                "INR",
                1L,
                "WLT-ALICE",
                2L,
                "WLT-BOB",
                "Dinner split",
                Instant.parse("2026-12-26T00:00:00Z")
        );

        publisher.publish(event);

        ArgumentCaptor<String> payloadCaptor = ArgumentCaptor.forClass(String.class);
        verify(kafkaTemplate).send(eq("payflow.transactions"), eq("ref-123"), payloadCaptor.capture());

        consumer.consume(payloadCaptor.getValue());

        ArgumentCaptor<TransactionCompletedEvent> eventCaptor = ArgumentCaptor.forClass(TransactionCompletedEvent.class);
        verify(notificationService).recordFromEvent(eventCaptor.capture());
        assertThat(eventCaptor.getValue().referenceId()).isEqualTo("ref-123");
        assertThat(eventCaptor.getValue().amount()).isEqualByComparingTo("250.0000");
        assertThat(eventCaptor.getValue().recipientUserId()).isEqualTo(2L);
    }
}
