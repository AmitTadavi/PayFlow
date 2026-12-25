package com.payflow.dto;

import com.payflow.entity.WalletTransaction;

import java.math.BigDecimal;
import java.time.Instant;

public record TransactionResponse(
        String referenceId,
        String type,
        String status,
        BigDecimal amount,
        String currency,
        String sourceWalletCode,
        String destinationWalletCode,
        String description,
        BigDecimal updatedBalance,
        Instant createdAt
) {
    public static TransactionResponse from(WalletTransaction tx, BigDecimal updatedBalance) {
        return new TransactionResponse(
                tx.getReferenceId(),
                tx.getType().name(),
                tx.getStatus().name(),
                tx.getAmount(),
                tx.getCurrency(),
                tx.getSourceWallet().getWalletCode(),
                tx.getDestinationWallet().getWalletCode(),
                tx.getDescription(),
                updatedBalance,
                tx.getCreatedAt()
        );
    }
}
