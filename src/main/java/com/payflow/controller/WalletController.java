package com.payflow.controller;

import com.payflow.config.OpenApiConfig;
import com.payflow.dto.TopUpRequest;
import com.payflow.dto.TransactionResponse;
import com.payflow.dto.WalletResponse;
import com.payflow.service.WalletService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/wallets")
@Tag(name = "Wallets", description = "Wallet balance and simulated top-up operations")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME)
public class WalletController {

    private final WalletService walletService;

    public WalletController(WalletService walletService) {
        this.walletService = walletService;
    }

    @GetMapping("/me")
    @Operation(summary = "Get the authenticated user's wallet details and current balance")
    public ResponseEntity<WalletResponse> myWallet(Authentication authentication) {
        return ResponseEntity.ok(walletService.getMyWallet(authentication.getName()));
    }

    @PostMapping("/top-up")
    @Operation(summary = "Simulated top-up (no real money) recorded via double-entry ledger")
    public ResponseEntity<TransactionResponse> topUp(
            Authentication authentication,
            @Valid @RequestBody TopUpRequest request) {
        return ResponseEntity.ok(walletService.topUp(authentication.getName(), request));
    }
}
