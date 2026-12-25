package com.payflow.controller;

import com.payflow.notification.TransactionCompletedEvent;
import com.payflow.repository.IdempotencyRecordRepository;
import com.payflow.repository.LedgerEntryRepository;
import com.payflow.repository.NotificationRepository;
import com.payflow.repository.UserRepository;
import com.payflow.repository.WalletRepository;
import com.payflow.repository.WalletTransactionRepository;
import com.payflow.service.NotificationService;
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
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class NotificationControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private NotificationService notificationService;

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

    private record RegisteredUser(Long id, String token) {
    }

    @BeforeEach
    void reset() {
        notificationRepository.deleteAll();
        idempotencyRecordRepository.deleteAll();
        ledgerEntryRepository.deleteAll();
        transactionRepository.deleteAll();
        walletRepository.findAll().stream()
                .filter(w -> w.getOwner() != null)
                .forEach(walletRepository::delete);
        userRepository.deleteAll();
    }

    private RegisteredUser register(String name, String email) throws Exception {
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
        return new RegisteredUser(json.get("user").get("id").asLong(), json.get("accessToken").asString());
    }

    @Test
    void recordsDeduplicatedNotificationsAndAllowsMarkAsRead() throws Exception {
        RegisteredUser alice = register("Alice", "alice@payflow.test");
        RegisteredUser bob = register("Bob", "bob@payflow.test");

        TransactionCompletedEvent transferEvent = new TransactionCompletedEvent(
                "tx-ref-999",
                "TRANSFER",
                new BigDecimal("125.0000"),
                "INR",
                alice.id(),
                "WLT-ALICE",
                bob.id(),
                "WLT-BOB",
                "Book refund",
                Instant.now()
        );

        // Deliver the exact same event twice to prove idempotent deduplication
        notificationService.recordFromEvent(transferEvent);
        notificationService.recordFromEvent(transferEvent);

        assertThat(notificationRepository.count()).isEqualTo(2);

        MvcResult bobList = mockMvc.perform(get("/api/notifications")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + bob.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].eventType").value("TRANSFER_RECEIVED"))
                .andExpect(jsonPath("$.content[0].read").value(false))
                .andReturn();

        long notificationId = objectMapper.readTree(bobList.getResponse().getContentAsString())
                .get("content").get(0).get("id").asLong();

        // Alice cannot mark Bob's notification as read
        mockMvc.perform(patch("/api/notifications/" + notificationId + "/read")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + alice.token()))
                .andExpect(status().isNotFound());

        // Bob marks his own notification as read
        mockMvc.perform(patch("/api/notifications/" + notificationId + "/read")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + bob.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.read").value(true));
    }
}
