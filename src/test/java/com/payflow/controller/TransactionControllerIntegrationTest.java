package com.payflow.controller;

import com.payflow.dto.TransferRequest;
import com.payflow.entity.EntryDirection;
import com.payflow.entity.Wallet;
import com.payflow.exception.InsufficientFundsException;
import com.payflow.repository.IdempotencyRecordRepository;
import com.payflow.repository.LedgerEntryRepository;
import com.payflow.repository.NotificationRepository;
import com.payflow.repository.UserRepository;
import com.payflow.repository.WalletRepository;
import com.payflow.repository.WalletTransactionRepository;
import com.payflow.service.TransactionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class TransactionControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private TransactionService transactionService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private WalletRepository walletRepository;

    @Autowired
    private WalletTransactionRepository transactionRepository;

    @Autowired
    private LedgerEntryRepository ledgerEntryRepository;

    @Autowired
    private IdempotencyRecordRepository idempotencyRecordRepository;

    @Autowired
    private NotificationRepository notificationRepository;

    private record UserSession(String email, String token, String walletCode) {
    }

    @BeforeEach
    void resetDatabase() {
        notificationRepository.deleteAll();
        idempotencyRecordRepository.deleteAll();
        ledgerEntryRepository.deleteAll();
        transactionRepository.deleteAll();
        walletRepository.findAll().stream()
                .filter(w -> w.getOwner() != null)
                .forEach(walletRepository::delete);
        userRepository.deleteAll();

        Wallet systemFunding = walletRepository.findByWalletCode(Wallet.SYSTEM_FUNDING_CODE).orElseThrow();
        BigDecimal delta = BigDecimal.ZERO.subtract(systemFunding.getBalance());
        if (delta.compareTo(BigDecimal.ZERO) != 0) {
            systemFunding.applyCredit(delta);
            walletRepository.save(systemFunding);
        }
    }

    private UserSession registerUser(String name, String email) throws Exception {
        MvcResult reg = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fullName": "%s",
                                  "email": "%s",
                                  "password": "StrongPassword1!"
                                }
                                """.formatted(name, email)))
                .andExpect(status().isCreated())
                .andReturn();
        String token = objectMapper.readTree(reg.getResponse().getContentAsString()).get("accessToken").asString();

        MvcResult wallet = mockMvc.perform(get("/api/wallets/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        String walletCode = objectMapper.readTree(wallet.getResponse().getContentAsString()).get("walletCode").asString();
        return new UserSession(email, token, walletCode);
    }

    private void topUp(String token, String amount) throws Exception {
        mockMvc.perform(post("/api/wallets/top-up")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "amount": %s }
                                """.formatted(amount)))
                .andExpect(status().isOk());
    }

    @Test
    void transferSupportsIdempotencyReplayMismatchAndHistory() throws Exception {
        UserSession alice = registerUser("Alice", "alice@payflow.test");
        UserSession bob = registerUser("Bob", "bob@payflow.test");
        topUp(alice.token(), "1000.00");

        String payload = """
                {
                  "recipientWalletCode": "%s",
                  "amount": 300.25,
                  "description": "Rent split"
                }
                """.formatted(bob.walletCode());

        // First call executes transfer
        MvcResult first = mockMvc.perform(post("/api/transactions/transfer")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + alice.token())
                        .header("Idempotency-Key", "tx-key-001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Idempotency-Replayed", "false"))
                .andExpect(jsonPath("$.type").value("TRANSFER"))
                .andExpect(jsonPath("$.updatedBalance").value(699.75))
                .andReturn();

        String firstRef = objectMapper.readTree(first.getResponse().getContentAsString()).get("referenceId").asString();

        // Retry with same key and same payload replays cached response with NO double debit
        mockMvc.perform(post("/api/transactions/transfer")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + alice.token())
                        .header("Idempotency-Key", "tx-key-001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Idempotency-Replayed", "true"))
                .andExpect(jsonPath("$.referenceId").value(firstRef))
                .andExpect(jsonPath("$.updatedBalance").value(699.75));

        // Reusing same key with different amount returns 409 Conflict
        mockMvc.perform(post("/api/transactions/transfer")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + alice.token())
                        .header("Idempotency-Key", "tx-key-001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "recipientWalletCode": "%s",
                                  "amount": 500.00,
                                  "description": "Rent split"
                                }
                                """.formatted(bob.walletCode())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));

        // Verify Alice & Bob balances and global ledger balance
        assertThat(walletRepository.findByWalletCode(alice.walletCode()).orElseThrow().getBalance())
                .isEqualByComparingTo("699.7500");
        assertThat(walletRepository.findByWalletCode(bob.walletCode()).orElseThrow().getBalance())
                .isEqualByComparingTo("300.2500");
        assertThat(ledgerEntryRepository.sumAmountByDirection(EntryDirection.DEBIT))
                .isEqualByComparingTo(ledgerEntryRepository.sumAmountByDirection(EntryDirection.CREDIT));
        assertThat(walletRepository.sumAllBalances()).isEqualByComparingTo("0.0000");

        // Verify history pagination (Alice has 2 records: newest TRANSFER, older TOP_UP)
        mockMvc.perform(get("/api/transactions/history?page=0&size=1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + alice.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].type").value("TRANSFER"))
                .andExpect(jsonPath("$.content[0].direction").value("OUTGOING"))
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.totalPages").value(2));

        mockMvc.perform(get("/api/transactions/history")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + bob.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].direction").value("INCOMING"))
                .andExpect(jsonPath("$.content[0].counterpartyWalletCode").value(alice.walletCode()));
    }

    @Test
    void rejectsMissingKeySelfTransferUnknownRecipientAndInsufficientFunds() throws Exception {
        UserSession alice = registerUser("Alice", "alice@payflow.test");
        UserSession bob = registerUser("Bob", "bob@payflow.test");
        topUp(alice.token(), "50.00");

        // Missing Idempotency-Key -> 400
        mockMvc.perform(post("/api/transactions/transfer")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + alice.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "recipientWalletCode": "%s", "amount": 10.00 }
                                """.formatted(bob.walletCode())))
                .andExpect(status().isBadRequest());

        // Self-transfer -> 400
        mockMvc.perform(post("/api/transactions/transfer")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + alice.token())
                        .header("Idempotency-Key", "self-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "recipientWalletCode": "%s", "amount": 10.00 }
                                """.formatted(alice.walletCode())))
                .andExpect(status().isBadRequest());

        // Unknown recipient -> 404
        mockMvc.perform(post("/api/transactions/transfer")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + alice.token())
                        .header("Idempotency-Key", "missing-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "recipientWalletCode": "WLT-DOESNOTEXIST", "amount": 10.00 }
                                """))
                .andExpect(status().isNotFound());

        // Insufficient funds -> 422
        mockMvc.perform(post("/api/transactions/transfer")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + alice.token())
                        .header("Idempotency-Key", "overdraft-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "recipientWalletCode": "%s", "amount": 75.00 }
                                """.formatted(bob.walletCode())))
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.status").value(422));

        assertThat(walletRepository.findByWalletCode(alice.walletCode()).orElseThrow().getBalance())
                .isEqualByComparingTo("50.0000");
        assertThat(idempotencyRecordRepository.count()).isZero();
    }

    @Test
    void preventsConcurrentOverspendingAcrossMultipleThreads() throws Exception {
        UserSession alice = registerUser("Alice", "alice@payflow.test");
        UserSession bob = registerUser("Bob", "bob@payflow.test");
        topUp(alice.token(), "100.00");

        int threads = 5;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger successes = new AtomicInteger();
        AtomicInteger insufficient = new AtomicInteger();

        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            final int idx = i;
            futures.add(pool.submit(() -> {
                ready.countDown();
                try {
                    start.await(5, TimeUnit.SECONDS);
                    transactionService.transfer(
                            alice.email(),
                            new TransferRequest(bob.walletCode(), new BigDecimal("60.00"), "Race attempt " + idx),
                            "race-key-" + idx
                    );
                    successes.incrementAndGet();
                } catch (InsufficientFundsException ex) {
                    insufficient.incrementAndGet();
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                }
            }));
        }

        ready.await(5, TimeUnit.SECONDS);
        start.countDown();
        for (Future<?> future : futures) {
            future.get(15, TimeUnit.SECONDS);
        }
        pool.shutdown();

        assertThat(successes.get()).isEqualTo(1);
        assertThat(insufficient.get()).isEqualTo(4);
        assertThat(walletRepository.findByWalletCode(alice.walletCode()).orElseThrow().getBalance())
                .isEqualByComparingTo("40.0000");
        assertThat(walletRepository.findByWalletCode(bob.walletCode()).orElseThrow().getBalance())
                .isEqualByComparingTo("60.0000");
        assertThat(walletRepository.sumAllBalances()).isEqualByComparingTo("0.0000");
    }

    @Test
    void concurrentDuplicateIdempotencyKeysChargeOnlyOnce() throws Exception {
        UserSession alice = registerUser("Alice", "alice@payflow.test");
        UserSession bob = registerUser("Bob", "bob@payflow.test");
        topUp(alice.token(), "200.00");

        int threads = 3;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<String>> futures = new ArrayList<>();

        for (int i = 0; i < threads; i++) {
            futures.add(pool.submit(() -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                return transactionService.transfer(
                        alice.email(),
                        new TransferRequest(bob.walletCode(), new BigDecimal("40.00"), "Double-click retry"),
                        "same-concurrent-key"
                ).response().referenceId();
            }));
        }

        ready.await(5, TimeUnit.SECONDS);
        start.countDown();

        Set<String> referenceIds = futures.stream()
                .map(f -> {
                    try {
                        return f.get(15, TimeUnit.SECONDS);
                    } catch (Exception ex) {
                        throw new RuntimeException(ex);
                    }
                })
                .collect(Collectors.toSet());
        pool.shutdown();

        assertThat(referenceIds).hasSize(1);
        assertThat(walletRepository.findByWalletCode(alice.walletCode()).orElseThrow().getBalance())
                .isEqualByComparingTo("160.0000");
        assertThat(walletRepository.findByWalletCode(bob.walletCode()).orElseThrow().getBalance())
                .isEqualByComparingTo("40.0000");
    }
}
