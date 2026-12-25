package com.payflow.dto;

import com.payflow.entity.Notification;

import java.time.Instant;

public record NotificationResponse(
        Long id,
        String transactionReferenceId,
        String eventType,
        String title,
        String message,
        boolean read,
        Instant createdAt
) {
    public static NotificationResponse from(Notification notification) {
        return new NotificationResponse(
                notification.getId(),
                notification.getTransactionReferenceId(),
                notification.getEventType(),
                notification.getTitle(),
                notification.getMessage(),
                notification.isRead(),
                notification.getCreatedAt()
        );
    }
}
