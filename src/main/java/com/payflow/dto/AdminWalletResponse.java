package com.payflow.dto;

import com.payflow.entity.Wallet;

import java.math.BigDecimal;
import java.time.Instant;

public record AdminWalletResponse(
        Long id,
        String walletCode,
        String accountType,
        String ownerEmail,
        String currency,
        BigDecimal balance,
        String status,
        Instant updatedAt
) {
    public static AdminWalletResponse from(Wallet wallet) {
        return new AdminWalletResponse(
                wallet.getId(),
                wallet.getWalletCode(),
                wallet.getAccountType().name(),
                wallet.getOwner() != null ? wallet.getOwner().getEmail() : null,
                wallet.getCurrency(),
                wallet.getBalance(),
                wallet.getStatus().name(),
                wallet.getUpdatedAt()
        );
    }
}
