package com.payflow.service;

import com.payflow.dto.PageResponse;
import com.payflow.dto.TransactionHistoryItemResponse;
import com.payflow.dto.TransactionResponse;
import com.payflow.dto.TransferRequest;
import com.payflow.entity.AccountType;
import com.payflow.entity.EntryDirection;
import com.payflow.entity.IdempotencyRecord;
import com.payflow.entity.LedgerEntry;
import com.payflow.entity.TransactionStatus;
import com.payflow.entity.TransactionType;
import com.payflow.entity.User;
import com.payflow.entity.Wallet;
import com.payflow.entity.WalletStatus;
import com.payflow.entity.WalletTransaction;
import com.payflow.exception.IdempotencyConflictException;
import com.payflow.exception.InsufficientFundsException;
import com.payflow.exception.ResourceNotFoundException;
import com.payflow.exception.WalletFrozenException;
import com.payflow.notification.TransactionCompletedEvent;
import com.payflow.repository.IdempotencyRecordRepository;
import com.payflow.repository.LedgerEntryRepository;
import com.payflow.repository.UserRepository;
import com.payflow.repository.WalletRepository;
import com.payflow.repository.WalletTransactionRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
public class TransactionService {

    public static final String TRANSFER_ENDPOINT = "/api/transactions/transfer";

    private final UserRepository userRepository;
    private final WalletRepository walletRepository;
    private final WalletTransactionRepository transactionRepository;
    private final LedgerEntryRepository ledgerEntryRepository;
    private final IdempotencyRecordRepository idempotencyRecordRepository;
    private final TransactionTemplate transactionTemplate;
    private final ObjectMapper objectMapper;
    private final ApplicationEventPublisher eventPublisher;

    public record TransferExecutionResult(TransactionResponse response, boolean replayed) {
    }

    public TransactionService(
            UserRepository userRepository,
            WalletRepository walletRepository,
            WalletTransactionRepository transactionRepository,
            LedgerEntryRepository ledgerEntryRepository,
            IdempotencyRecordRepository idempotencyRecordRepository,
            TransactionTemplate transactionTemplate,
            ObjectMapper objectMapper,
            ApplicationEventPublisher eventPublisher) {
        this.userRepository = userRepository;
        this.walletRepository = walletRepository;
        this.transactionRepository = transactionRepository;
        this.ledgerEntryRepository = ledgerEntryRepository;
        this.idempotencyRecordRepository = idempotencyRecordRepository;
        this.transactionTemplate = transactionTemplate;
        this.objectMapper = objectMapper;
        this.eventPublisher = eventPublisher;
    }

    public TransferExecutionResult transfer(String senderEmail, TransferRequest request, String rawIdempotencyKey) {
        String idempotencyKey = validateIdempotencyKey(rawIdempotencyKey);
        String recipientCode = request.recipientWalletCode().trim();
        BigDecimal amount = Wallet.normalize(request.amount());
        String description = (request.description() == null || request.description().isBlank())
                ? "Wallet transfer"
                : request.description().trim();
        String requestHash = hashRequest(recipientCode, amount, description);

        try {
            return transactionTemplate.execute(
                    status -> executeTransferTx(senderEmail, recipientCode, amount, description, idempotencyKey, requestHash)
            );
        } catch (DataIntegrityViolationException ex) {
            // Handles concurrent duplicate-key race under MySQL REPEATABLE_READ:
            // re-read the winning transaction's committed idempotency response in a fresh transaction.
            return transactionTemplate.execute(status -> {
                User sender = findUserByEmail(senderEmail);
                return findExistingIdempotencyResult(sender.getId(), idempotencyKey, requestHash)
                        .orElseThrow(() -> ex);
            });
        }
    }

    private TransferExecutionResult executeTransferTx(
            String senderEmail,
            String recipientCode,
            BigDecimal amount,
            String description,
            String idempotencyKey,
            String requestHash) {

        User sender = findUserByEmail(senderEmail);

        Optional<TransferExecutionResult> existing =
                findExistingIdempotencyResult(sender.getId(), idempotencyKey, requestHash);
        if (existing.isPresent()) {
            return existing.get();
        }

        Long senderWalletId = walletRepository.findIdByOwnerId(sender.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Sender wallet not found"));
        Long recipientWalletId = walletRepository.findIdByWalletCodeAndAccountType(recipientCode, AccountType.USER_WALLET)
                .orElseThrow(() -> new ResourceNotFoundException("Recipient wallet not found: " + recipientCode));

        if (senderWalletId.equals(recipientWalletId)) {
            throw new IllegalArgumentException("Cannot transfer money to the same wallet");
        }

        // Fetch scalar IDs first so Hibernate's L1 cache holds no stale Wallet version before FOR UPDATE.
        // Lock both wallets in ascending ID order to prevent deadlocks and overspending.
        Wallet[] locked = lockInOrder(senderWalletId, recipientWalletId);
        Wallet senderWallet = locked[0].getId().equals(senderWalletId) ? locked[0] : locked[1];
        Wallet recipientWallet = locked[0].getId().equals(recipientWalletId) ? locked[0] : locked[1];

        // Re-check after acquiring lock in case another thread with the same key finished first.
        Optional<TransferExecutionResult> existingAfterLock =
                findExistingIdempotencyResult(sender.getId(), idempotencyKey, requestHash);
        if (existingAfterLock.isPresent()) {
            return existingAfterLock.get();
        }

        if (senderWallet.getStatus() == WalletStatus.FROZEN) {
            throw new WalletFrozenException(senderWallet.getWalletCode());
        }
        if (recipientWallet.getStatus() == WalletStatus.FROZEN) {
            throw new WalletFrozenException(recipientWallet.getWalletCode());
        }
        if (!senderWallet.getCurrency().equals(recipientWallet.getCurrency())) {
            throw new IllegalArgumentException("Currency mismatch between wallets");
        }
        if (senderWallet.getBalance().compareTo(amount) < 0) {
            throw new InsufficientFundsException(senderWallet.getWalletCode());
        }

        BigDecimal senderBalanceAfter = senderWallet.applyDebit(amount);
        BigDecimal recipientBalanceAfter = recipientWallet.applyCredit(amount);

        WalletTransaction tx = new WalletTransaction(
                UUID.randomUUID().toString(),
                TransactionType.TRANSFER,
                TransactionStatus.COMPLETED,
                amount,
                senderWallet.getCurrency(),
                senderWallet,
                recipientWallet,
                description,
                sender
        );
        WalletTransaction savedTx = transactionRepository.save(tx);

        LedgerEntry debitEntry = new LedgerEntry(
                savedTx, senderWallet, EntryDirection.DEBIT, amount, senderBalanceAfter
        );
        LedgerEntry creditEntry = new LedgerEntry(
                savedTx, recipientWallet, EntryDirection.CREDIT, amount, recipientBalanceAfter
        );
        ledgerEntryRepository.saveAll(List.of(debitEntry, creditEntry));

        TransactionResponse response = TransactionResponse.from(savedTx, senderBalanceAfter);
        String serializedResponse = objectMapper.writeValueAsString(response);

        idempotencyRecordRepository.saveAndFlush(new IdempotencyRecord(
                sender,
                TRANSFER_ENDPOINT,
                idempotencyKey,
                requestHash,
                200,
                serializedResponse
        ));

        Long recipientUserId = recipientWallet.getOwner() != null ? recipientWallet.getOwner().getId() : null;
        eventPublisher.publishEvent(new TransactionCompletedEvent(
                savedTx.getReferenceId(),
                savedTx.getType().name(),
                amount,
                senderWallet.getCurrency(),
                sender.getId(),
                senderWallet.getWalletCode(),
                recipientUserId,
                recipientWallet.getWalletCode(),
                description,
                savedTx.getCreatedAt()
        ));

        return new TransferExecutionResult(response, false);
    }

    @Transactional(readOnly = true)
    public PageResponse<TransactionHistoryItemResponse> getHistory(String email, Pageable pageable) {
        User user = findUserByEmail(email);
        Wallet wallet = walletRepository.findByOwnerId(user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Wallet not found for user"));

        Page<TransactionHistoryItemResponse> page = transactionRepository
                .findAllByWalletId(wallet.getId(), pageable)
                .map(tx -> {
                    boolean isOutgoing = tx.getSourceWallet().getId().equals(wallet.getId());
                    String direction = isOutgoing ? "OUTGOING" : "INCOMING";
                    String counterpartyCode = isOutgoing
                            ? tx.getDestinationWallet().getWalletCode()
                            : tx.getSourceWallet().getWalletCode();
                    return new TransactionHistoryItemResponse(
                            tx.getReferenceId(),
                            tx.getType().name(),
                            tx.getStatus().name(),
                            direction,
                            tx.getAmount(),
                            tx.getCurrency(),
                            counterpartyCode,
                            tx.getDescription(),
                            tx.getCreatedAt()
                    );
                });

        return PageResponse.from(page);
    }

    private Optional<TransferExecutionResult> findExistingIdempotencyResult(
            Long userId, String idempotencyKey, String requestHash) {
        return idempotencyRecordRepository
                .findByUserIdAndEndpointAndIdempotencyKey(userId, TRANSFER_ENDPOINT, idempotencyKey)
                .map(record -> {
                    if (!record.getRequestHash().equals(requestHash)) {
                        throw new IdempotencyConflictException(
                                "Idempotency-Key '" + idempotencyKey + "' was already used with a different request payload"
                        );
                    }
                    TransactionResponse cached = objectMapper.readValue(record.getResponseBody(), TransactionResponse.class);
                    return new TransferExecutionResult(cached, true);
                });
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

    private String validateIdempotencyKey(String rawKey) {
        if (rawKey == null || rawKey.isBlank()) {
            throw new IllegalArgumentException("Idempotency-Key header must not be blank");
        }
        String trimmed = rawKey.trim();
        if (trimmed.length() > 100) {
            throw new IllegalArgumentException("Idempotency-Key header must be at most 100 characters");
        }
        return trimmed;
    }

    private String hashRequest(String recipientCode, BigDecimal amount, String description) {
        String canonical = recipientCode + "|" + amount.toPlainString() + "|" + description;
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashed = digest.digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashed);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm not available", ex);
        }
    }

    private User findUserByEmail(String email) {
        return userRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }
}
