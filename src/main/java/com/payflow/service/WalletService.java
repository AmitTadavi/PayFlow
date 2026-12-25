package com.payflow.service;

import com.payflow.dto.TopUpRequest;
import com.payflow.dto.TransactionResponse;
import com.payflow.dto.WalletResponse;
import com.payflow.entity.AccountType;
import com.payflow.entity.EntryDirection;
import com.payflow.entity.LedgerEntry;
import com.payflow.entity.TransactionStatus;
import com.payflow.entity.TransactionType;
import com.payflow.entity.User;
import com.payflow.entity.Wallet;
import com.payflow.entity.WalletStatus;
import com.payflow.entity.WalletTransaction;
import com.payflow.exception.ResourceNotFoundException;
import com.payflow.exception.WalletFrozenException;
import com.payflow.notification.TransactionCompletedEvent;
import com.payflow.repository.LedgerEntryRepository;
import com.payflow.repository.UserRepository;
import com.payflow.repository.WalletRepository;
import com.payflow.repository.WalletTransactionRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Service
public class WalletService {

    private final WalletRepository walletRepository;
    private final UserRepository userRepository;
    private final WalletTransactionRepository transactionRepository;
    private final LedgerEntryRepository ledgerEntryRepository;
    private final ApplicationEventPublisher eventPublisher;

    public WalletService(
            WalletRepository walletRepository,
            UserRepository userRepository,
            WalletTransactionRepository transactionRepository,
            LedgerEntryRepository ledgerEntryRepository,
            ApplicationEventPublisher eventPublisher) {
        this.walletRepository = walletRepository;
        this.userRepository = userRepository;
        this.transactionRepository = transactionRepository;
        this.ledgerEntryRepository = ledgerEntryRepository;
        this.eventPublisher = eventPublisher;
    }

    @Transactional
    public Wallet createUserWallet(User user) {
        String code = "WLT-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase();
        Wallet wallet = new Wallet(user, code, Wallet.DEFAULT_CURRENCY, AccountType.USER_WALLET);
        return walletRepository.save(wallet);
    }

    @Transactional(readOnly = true)
    public WalletResponse getMyWallet(String email) {
        User user = findUserByEmail(email);
        Wallet wallet = walletRepository.findByOwnerId(user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Wallet not found for user"));
        return WalletResponse.from(wallet);
    }

    /**
     * Simulated wallet top-up using double-entry bookkeeping:
     * DEBIT  SYSTEM_FUNDING (-amount)
     * CREDIT USER_WALLET    (+amount)
     */
    @Transactional
    public TransactionResponse topUp(String email, TopUpRequest request) {
        User user = findUserByEmail(email);
        Long userWalletId = walletRepository.findIdByOwnerId(user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Wallet not found for user"));
        Long fundingWalletId = walletRepository.findIdByWalletCode(Wallet.SYSTEM_FUNDING_CODE)
                .orElseThrow(() -> new IllegalStateException("System funding wallet is not initialized"));

        // Fetch scalar IDs first so Hibernate's L1 cache holds no stale Wallet version before FOR UPDATE.
        // Lock wallets in deterministic ascending ID order to prevent deadlocks.
        Wallet[] locked = lockInOrder(fundingWalletId, userWalletId);
        Wallet fundingWallet = locked[0].getId().equals(fundingWalletId) ? locked[0] : locked[1];
        Wallet userWallet = locked[0].getId().equals(userWalletId) ? locked[0] : locked[1];

        if (userWallet.getStatus() == WalletStatus.FROZEN) {
            throw new WalletFrozenException(userWallet.getWalletCode());
        }

        BigDecimal amount = Wallet.normalize(request.amount());
        BigDecimal fundingBalanceAfter = fundingWallet.applyDebit(amount);
        BigDecimal userBalanceAfter = userWallet.applyCredit(amount);

        String description = (request.description() == null || request.description().isBlank())
                ? "Simulated wallet top-up"
                : request.description().trim();

        WalletTransaction transaction = new WalletTransaction(
                UUID.randomUUID().toString(),
                TransactionType.TOP_UP,
                TransactionStatus.COMPLETED,
                amount,
                userWallet.getCurrency(),
                fundingWallet,
                userWallet,
                description,
                user
        );
        WalletTransaction savedTx = transactionRepository.save(transaction);

        LedgerEntry debitEntry = new LedgerEntry(
                savedTx, fundingWallet, EntryDirection.DEBIT, amount, fundingBalanceAfter
        );
        LedgerEntry creditEntry = new LedgerEntry(
                savedTx, userWallet, EntryDirection.CREDIT, amount, userBalanceAfter
        );
        ledgerEntryRepository.saveAll(List.of(debitEntry, creditEntry));

        eventPublisher.publishEvent(new TransactionCompletedEvent(
                savedTx.getReferenceId(),
                savedTx.getType().name(),
                amount,
                userWallet.getCurrency(),
                null,
                fundingWallet.getWalletCode(),
                user.getId(),
                userWallet.getWalletCode(),
                description,
                savedTx.getCreatedAt()
        ));

        return TransactionResponse.from(savedTx, userBalanceAfter);
    }

    private Wallet[] lockInOrder(Long firstId, Long secondId) {
        Long low = Math.min(firstId, secondId);
        Long high = Math.max(firstId, secondId);
        Wallet firstLocked = walletRepository.findByIdForUpdate(low)
                .orElseThrow(() -> new ResourceNotFoundException("Wallet not found: " + low));
        Wallet secondLocked = walletRepository.findByIdForUpdate(high)
                .orElseThrow(() -> new ResourceNotFoundException("Wallet not found: " + high));
        return new Wallet[]{firstLocked, secondLocked};
    }

    private User findUserByEmail(String email) {
        return userRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }
}
