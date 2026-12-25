package com.payflow.dto;

import java.math.BigDecimal;
import java.time.Instant;

public record TransactionHistoryItemResponse(
        String referenceId,
        String type,
        String status,
        String direction,
        BigDecimal amount,
        String currency,
        String counterpartyWalletCode,
        String description,
        Instant createdAt
) {
}
