package com.payflow.controller;

import com.payflow.config.OpenApiConfig;
import com.payflow.dto.AdminTransactionResponse;
import com.payflow.dto.AdminUserResponse;
import com.payflow.dto.AdminWalletResponse;
import com.payflow.dto.PageResponse;
import com.payflow.dto.ReconciliationResponse;
import com.payflow.entity.WalletStatus;
import com.payflow.service.AdminService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Admin", description = "Role-restricted admin operations and double-entry ledger reconciliation")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME)
public class AdminController {

    private final AdminService adminService;

    public AdminController(AdminService adminService) {
        this.adminService = adminService;
    }

    @GetMapping("/users")
    @Operation(summary = "List registered users (paginated)")
    public ResponseEntity<PageResponse<AdminUserResponse>> users(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(adminService.listUsers(pageRequest(page, size, "id")));
    }

    @GetMapping("/wallets")
    @Operation(summary = "List all wallets including balances and statuses (paginated)")
    public ResponseEntity<PageResponse<AdminWalletResponse>> wallets(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(adminService.listWallets(pageRequest(page, size, "id")));
    }

    @PatchMapping("/wallets/{walletCode}/freeze")
    @Operation(summary = "Freeze a user wallet so it cannot send or receive funds")
    public ResponseEntity<AdminWalletResponse> freezeWallet(@PathVariable String walletCode) {
        return ResponseEntity.ok(adminService.updateWalletStatus(walletCode, WalletStatus.FROZEN));
    }

    @PatchMapping("/wallets/{walletCode}/unfreeze")
    @Operation(summary = "Unfreeze a previously frozen user wallet")
    public ResponseEntity<AdminWalletResponse> unfreezeWallet(@PathVariable String walletCode) {
        return ResponseEntity.ok(adminService.updateWalletStatus(walletCode, WalletStatus.ACTIVE));
    }

    @GetMapping("/transactions")
    @Operation(summary = "List all system transactions newest-first (paginated)")
    public ResponseEntity<PageResponse<AdminTransactionResponse>> transactions(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(adminService.listTransactions(
                PageRequest.of(Math.max(0, page), clampSize(size), Sort.by(Sort.Direction.DESC, "createdAt", "id"))
        ));
    }

    @GetMapping("/reconciliation")
    @Operation(summary = "Verify double-entry ledger invariants (SUM(debits) == SUM(credits) and SUM(balances) == 0)")
    public ResponseEntity<ReconciliationResponse> reconcile() {
        return ResponseEntity.ok(adminService.reconcileLedger());
    }

    private PageRequest pageRequest(int page, int size, String sortField) {
        return PageRequest.of(Math.max(0, page), clampSize(size), Sort.by(Sort.Direction.ASC, sortField));
    }

    private int clampSize(int size) {
        return Math.min(Math.max(1, size), 100);
    }
}
