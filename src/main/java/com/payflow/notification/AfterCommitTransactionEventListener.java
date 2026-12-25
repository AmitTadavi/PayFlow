package com.payflow.notification;

import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Publishes Kafka events strictly AFTER the database transaction commits,
 * preventing phantom notifications if a transfer or top-up rolls back.
 */
@Component
public class AfterCommitTransactionEventListener {

    private final TransactionEventPublisher eventPublisher;

    public AfterCommitTransactionEventListener(TransactionEventPublisher eventPublisher) {
        this.eventPublisher = eventPublisher;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onTransactionCompleted(TransactionCompletedEvent event) {
        eventPublisher.publish(event);
    }
}
