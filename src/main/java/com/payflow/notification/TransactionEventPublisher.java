package com.payflow.notification;

public interface TransactionEventPublisher {

    void publish(TransactionCompletedEvent event);
}
