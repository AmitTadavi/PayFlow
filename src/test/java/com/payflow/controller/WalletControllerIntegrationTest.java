package com.payflow.controller;

import com.payflow.entity.EntryDirection;
import com.payflow.entity.LedgerEntry;
import com.payflow.entity.Wallet;
import com.payflow.entity.WalletStatus;
import com.payflow.repository.IdempotencyRecordRepository;
import com.payflow.repository.LedgerEntryRepository;
import com.payflow.repository.NotificationRepository;
import com.payflow.repository.UserRepository;
import com.payflow.repository.WalletRepository;
import com.payflow.repository.WalletTransactionRepository;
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
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class WalletControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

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

    @BeforeEach
    void resetUserData() {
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

    private String registerAndGetToken(String name, String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/register")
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
        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        return json.get("accessToken").asString();
    }

    @Test
    void registeredUserGetsWalletAndTopUpCreatesBalancedLedgerEntries() throws Exception {
        String token = registerAndGetToken("Alice", "alice@payflow.test");

        mockMvc.perform(get("/api/wallets/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currency").value("INR"))
                .andExpect(jsonPath("$.balance").value(0))
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        mockMvc.perform(post("/api/wallets/top-up")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "amount": 500.50,
                                  "description": "Initial demo funding"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("TOP_UP"))
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.amount").value(500.5))
                .andExpect(jsonPath("$.updatedBalance").value(500.5))
                .andExpect(jsonPath("$.sourceWalletCode").value(Wallet.SYSTEM_FUNDING_CODE));

        // Verify double-entry accounting invariants
        List<LedgerEntry> entries = ledgerEntryRepository.findAll();
        assertThat(entries).hasSize(2);
        BigDecimal totalDebits = ledgerEntryRepository.sumAmountByDirection(EntryDirection.DEBIT);
        BigDecimal totalCredits = ledgerEntryRepository.sumAmountByDirection(EntryDirection.CREDIT);
        assertThat(totalDebits).isEqualByComparingTo("500.5000");
        assertThat(totalCredits).isEqualByComparingTo("500.5000");
        assertThat(walletRepository.sumAllBalances()).isEqualByComparingTo("0.0000");
    }

    @Test
    void rejectsInvalidTopUpAmountsAndFrozenWallet() throws Exception {
        String token = registerAndGetToken("Bob", "bob@payflow.test");

        mockMvc.perform(post("/api/wallets/top-up")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "amount": 0 }
                                """))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/wallets/top-up")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "amount": 10.123 }
                                """))
                .andExpect(status().isBadRequest());

        Wallet wallet = walletRepository.findAll().stream()
                .filter(w -> w.getOwner() != null)
                .findFirst()
                .orElseThrow();
        wallet.setStatus(WalletStatus.FROZEN);
        walletRepository.save(wallet);

        mockMvc.perform(post("/api/wallets/top-up")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "amount": 100.00 }
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));

        assertThat(ledgerEntryRepository.count()).isZero();
    }

    @Test
    void walletEndpointsRequireAuthentication() throws Exception {
        mockMvc.perform(get("/api/wallets/me"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/wallets/top-up")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "amount": 50.00 }
                                """))
                .andExpect(status().isUnauthorized());
    }
}
