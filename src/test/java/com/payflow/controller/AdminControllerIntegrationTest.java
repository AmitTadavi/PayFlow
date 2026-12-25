package com.payflow.controller;

import com.payflow.entity.Role;
import com.payflow.entity.User;
import com.payflow.entity.Wallet;
import com.payflow.repository.IdempotencyRecordRepository;
import com.payflow.repository.LedgerEntryRepository;
import com.payflow.repository.NotificationRepository;
import com.payflow.repository.UserRepository;
import com.payflow.repository.WalletRepository;
import com.payflow.repository.WalletTransactionRepository;
import com.payflow.service.WalletService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AdminControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private WalletService walletService;

    @Autowired
    private NotificationRepository notificationRepository;

    @Autowired
    private IdempotencyRecordRepository idempotencyRecordRepository;

    @Autowired
    private LedgerEntryRepository ledgerEntryRepository;

    @Autowired
    private WalletTransactionRepository transactionRepository;

    @Autowired
    private WalletRepository walletRepository;

    @Autowired
    private UserRepository userRepository;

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

    private String login(String email, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "%s",
                                  "password": "%s"
                                }
                                """.formatted(email, password)))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("accessToken").asString();
    }

    @Test
    void adminEndpointsManageWalletsAndReportBalancedReconciliation() throws Exception {
        // Seed an ADMIN account directly for test verification
        User admin = userRepository.save(new User(
                "Test Admin",
                "admin@payflow.test",
                passwordEncoder.encode("AdminPass123!"),
                Role.ADMIN
        ));
        walletService.createUserWallet(admin);
        String adminToken = login("admin@payflow.test", "AdminPass123!");

        // Register a normal USER
        MvcResult reg = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fullName": "Alice User",
                                  "email": "alice@payflow.test",
                                  "password": "UserPass123!"
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String userToken = objectMapper.readTree(reg.getResponse().getContentAsString()).get("accessToken").asString();

        // Standard USER is denied on admin routes
        mockMvc.perform(get("/api/admin/reconciliation")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isForbidden());

        // Perform a top-up as Alice
        mockMvc.perform(post("/api/wallets/top-up")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "amount": 250.00 }
                                """))
                .andExpect(status().isOk());

        MvcResult aliceWalletRes = mockMvc.perform(get("/api/wallets/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isOk())
                .andReturn();
        String aliceWalletCode = objectMapper.readTree(aliceWalletRes.getResponse().getContentAsString())
                .get("walletCode").asString();

        // Admin lists users, wallets, transactions
        mockMvc.perform(get("/api/admin/users")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));

        mockMvc.perform(get("/api/admin/transactions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));

        // Admin freezes Alice's wallet -> top-up now fails with 409
        mockMvc.perform(patch("/api/admin/wallets/" + aliceWalletCode + "/freeze")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FROZEN"));

        mockMvc.perform(post("/api/wallets/top-up")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "amount": 50.00 }
                                """))
                .andExpect(status().isConflict());

        // Admin cannot freeze the system funding wallet
        mockMvc.perform(patch("/api/admin/wallets/" + Wallet.SYSTEM_FUNDING_CODE + "/freeze")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isBadRequest());

        // Admin unfreezes Alice's wallet
        mockMvc.perform(patch("/api/admin/wallets/" + aliceWalletCode + "/unfreeze")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        // Reconciliation confirms balanced double-entry ledger
        mockMvc.perform(get("/api/admin/reconciliation")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ledgerBalanced").value(true))
                .andExpect(jsonPath("$.walletBalancesZero").value(true))
                .andExpect(jsonPath("$.totalDebits").value(250.0))
                .andExpect(jsonPath("$.totalCredits").value(250.0))
                .andExpect(jsonPath("$.totalTransactions").value(1))
                .andExpect(jsonPath("$.totalLedgerEntries").value(2));
    }
}
