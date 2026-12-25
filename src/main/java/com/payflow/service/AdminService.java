package com.payflow.service;

import com.payflow.dto.AdminTransactionResponse;
import com.payflow.dto.AdminUserResponse;
import com.payflow.dto.AdminWalletResponse;
import com.payflow.dto.PageResponse;
import com.payflow.dto.ReconciliationResponse;
import com.payflow.entity.AccountType;
import com.payflow.entity.EntryDirection;
import com.payflow.entity.Wallet;
import com.payflow.entity.WalletStatus;
import com.payflow.exception.ResourceNotFoundException;
import com.payflow.repository.LedgerEntryRepository;
import com.payflow.repository.UserRepository;
import com.payflow.repository.WalletRepository;
import com.payflow.repository.WalletTransactionRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;

@Service
public class AdminService {

    private final UserRepository userRepository;
    private final WalletRepository walletRepository;
    private final WalletTransactionRepository transactionRepository;
    private final LedgerEntryRepository ledgerEntryRepository;

    public AdminService(
            UserRepository userRepository,
            WalletRepository walletRepository,
            WalletTransactionRepository transactionRepository,
            LedgerEntryRepository ledgerEntryRepository) {
        this.userRepository = userRepository;
        this.walletRepository = walletRepository;
        this.transactionRepository = transactionRepository;
        this.ledgerEntryRepository = ledgerEntryRepository;
    }

    @Transactional(readOnly = true)
    public PageResponse<AdminUserResponse> listUsers(Pageable pageable) {
        return PageResponse.from(userRepository.findAll(pageable).map(AdminUserResponse::from));
    }

    @Transactional(readOnly = true)
    public PageResponse<AdminWalletResponse> listWallets(Pageable pageable) {
        return PageResponse.from(walletRepository.findAll(pageable).map(AdminWalletResponse::from));
    }

    @Transactional
    public AdminWalletResponse updateWalletStatus(String walletCode, WalletStatus newStatus) {
        Wallet wallet = walletRepository.findByWalletCode(walletCode.trim())
                .orElseThrow(() -> new ResourceNotFoundException("Wallet not found: " + walletCode));
        if (wallet.getAccountType() == AccountType.SYSTEM_FUNDING) {
            throw new IllegalArgumentException("System funding wallet status cannot be modified");
        }
        wallet.setStatus(newStatus);
        return AdminWalletResponse.from(wallet);
    }

    @Transactional(readOnly = true)
    public PageResponse<AdminTransactionResponse> listTransactions(Pageable pageable) {
        Page<AdminTransactionResponse> page = transactionRepository.findAll(pageable)
                .map(tx -> new AdminTransactionResponse(
                        tx.getReferenceId(),
                        tx.getType().name(),
                        tx.getStatus().name(),
                        tx.getAmount(),
                        tx.getCurrency(),
                        tx.getSourceWallet().getWalletCode(),
                        tx.getDestinationWallet().getWalletCode(),
                        tx.getDescription(),
                        tx.getCreatedAt()
                ));
        return PageResponse.from(page);
    }

    @Transactional(readOnly = true)
    public ReconciliationResponse reconcileLedger() {
        BigDecimal totalDebits = ledgerEntryRepository.sumAmountByDirection(EntryDirection.DEBIT);
        BigDecimal totalCredits = ledgerEntryRepository.sumAmountByDirection(EntryDirection.CREDIT);
        BigDecimal sumBalances = walletRepository.sumAllBalances();

        return new ReconciliationResponse(
                totalDebits,
                totalCredits,
                totalDebits.compareTo(totalCredits) == 0,
                sumBalances,
                sumBalances.compareTo(BigDecimal.ZERO) == 0,
                userRepository.count(),
                walletRepository.count(),
                transactionRepository.count(),
                ledgerEntryRepository.count(),
                Instant.now()
        );
    }
}
