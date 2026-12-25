package com.payflow.dto;

import java.math.BigDecimal;
import java.time.Instant;

public record ReconciliationResponse(
        BigDecimal totalDebits,
        BigDecimal totalCredits,
        boolean ledgerBalanced,
        BigDecimal sumAllWalletBalances,
        boolean walletBalancesZero,
        long totalUsers,
        long totalWallets,
        long totalTransactions,
        long totalLedgerEntries,
        Instant checkedAt
) {
}
