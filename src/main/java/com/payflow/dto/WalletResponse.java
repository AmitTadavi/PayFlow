package com.payflow.dto;

import com.payflow.entity.Wallet;

import java.math.BigDecimal;
import java.time.Instant;

public record WalletResponse(
        Long id,
        String walletCode,
        String currency,
        BigDecimal balance,
        String status,
        Instant updatedAt
) {
    public static WalletResponse from(Wallet wallet) {
        return new WalletResponse(
                wallet.getId(),
                wallet.getWalletCode(),
                wallet.getCurrency(),
                wallet.getBalance(),
                wallet.getStatus().name(),
                wallet.getUpdatedAt()
        );
    }
}
