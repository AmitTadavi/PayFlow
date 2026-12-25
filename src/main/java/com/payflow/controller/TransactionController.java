package com.payflow.controller;

import com.payflow.config.OpenApiConfig;
import com.payflow.dto.PageResponse;
import com.payflow.dto.TransactionHistoryItemResponse;
import com.payflow.dto.TransactionResponse;
import com.payflow.dto.TransferRequest;
import com.payflow.service.TransactionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/transactions")
@Tag(name = "Transactions", description = "Idempotent P2P wallet transfers and transaction history")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME)
public class TransactionController {

    private final TransactionService transactionService;

    public TransactionController(TransactionService transactionService) {
        this.transactionService = transactionService;
    }

    @PostMapping("/transfer")
    @Operation(summary = "Transfer money to another wallet (requires Idempotency-Key header)")
    public ResponseEntity<TransactionResponse> transfer(
            Authentication authentication,
            @Parameter(description = "Unique client key preventing duplicate charges on retries", required = true)
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody TransferRequest request) {

        TransactionService.TransferExecutionResult result =
                transactionService.transfer(authentication.getName(), request, idempotencyKey);

        return ResponseEntity.ok()
                .header("X-Idempotency-Replayed", String.valueOf(result.replayed()))
                .body(result.response());
    }

    @GetMapping("/history")
    @Operation(summary = "Get paginated transaction history for the authenticated user's wallet")
    public ResponseEntity<PageResponse<TransactionHistoryItemResponse>> history(
            Authentication authentication,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {

        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 100);
        return ResponseEntity.ok(
                transactionService.getHistory(authentication.getName(), PageRequest.of(safePage, safeSize))
        );
    }
}
