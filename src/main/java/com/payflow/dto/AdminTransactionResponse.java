package com.payflow.dto;

import java.math.BigDecimal;
import java.time.Instant;

public record AdminTransactionResponse(
        String referenceId,
        String type,
        String status,
        BigDecimal amount,
        String currency,
        String sourceWalletCode,
        String destinationWalletCode,
        String description,
        Instant createdAt
) {
}
