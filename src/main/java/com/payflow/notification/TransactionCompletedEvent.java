package com.payflow.notification;

import java.math.BigDecimal;
import java.time.Instant;

public record TransactionCompletedEvent(
        String referenceId,
        String transactionType,
        BigDecimal amount,
        String currency,
        Long senderUserId,
        String senderWalletCode,
        Long recipientUserId,
        String recipientWalletCode,
        String description,
        Instant occurredAt
) {
}
