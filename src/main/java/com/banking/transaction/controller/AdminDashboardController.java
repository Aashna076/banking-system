package com.banking.transaction.controller;

import com.banking.transaction.dto.AdminAccountResponse;
import com.banking.transaction.dto.AdminAccountsSummaryResponse;
import com.banking.transaction.dto.AdminCustomerResponse;
import com.banking.transaction.dto.AdminDashboardResponse;
import com.banking.transaction.dto.AdminTransactionResponse;
import com.banking.transaction.dto.AdminTransactionsSummaryResponse;
import com.banking.transaction.entity.AccountStatus;
import com.banking.transaction.entity.TransactionStatus;
import com.banking.transaction.entity.TransactionType;
import com.banking.transaction.service.AccountService;
import com.banking.transaction.service.AdminDashboardService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/admin")
public class AdminDashboardController {

    private static final Map<String, String> ALLOWED_ACCOUNT_SORT_FIELDS =
            Map.of(
                    "createdAt", "createdAt",
                    "balance", "balance",
                    "accountNumber", "accountNumber",
                    "accountId", "accountId");

    private final AdminDashboardService dashboardService;
    private final AccountService accountService;

    public AdminDashboardController(
            AdminDashboardService dashboardService,
            AccountService accountService) {
        this.dashboardService = dashboardService;
        this.accountService = accountService;
    }

    @GetMapping("/dashboard")
    public ResponseEntity<AdminDashboardResponse> getDashboard() {
        return ResponseEntity.ok(dashboardService.getDashboard());
    }

    @GetMapping("/customers")
    public ResponseEntity<List<AdminCustomerResponse>> getCustomers() {
        return ResponseEntity.ok(dashboardService.getCustomers());
    }

    /**
     * Bounded compatibility endpoint for legacy array callers (returns at most
     * the 100 newest accounts). UI clients must use {@code /api/admin/accounts/paged}.
     */
    @Deprecated(since = "phase-3")
    @GetMapping("/accounts")
    public ResponseEntity<List<AdminAccountResponse>> getAccounts() {
        return ResponseEntity.ok(dashboardService.getAccounts());
    }

    @GetMapping("/accounts/paged")
    public ResponseEntity<Page<AdminAccountResponse>> getAccountsPaged(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) AccountStatus status,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "createdAt") String sortBy,
            @RequestParam(defaultValue = "DESC") Sort.Direction sortDir) {
        String sortField = ALLOWED_ACCOUNT_SORT_FIELDS.getOrDefault(
                sortBy, "createdAt");
        Sort sort = sortField.equals("accountId")
                ? Sort.by(sortDir, "accountId")
                : Sort.by(sortDir, sortField)
                        .and(Sort.by(sortDir, "accountId"));
        Pageable pageable = PageRequest.of(
                Math.max(page, 0),
                Math.min(Math.max(size, 1), 100),
                sort);
        return ResponseEntity.ok(
                dashboardService.getAccountsPaged(pageable, status, search));
    }

    @GetMapping("/accounts/summary")
    public ResponseEntity<AdminAccountsSummaryResponse> getAccountsSummary() {
        return ResponseEntity.ok(dashboardService.getAccountsSummary());
    }

    @PatchMapping("/accounts/{accountId}/freeze")
    public ResponseEntity<AdminAccountResponse> freezeAccount(
            @PathVariable Long accountId) {
        return ResponseEntity.ok(accountService.freezeAccount(accountId));
    }

    @PatchMapping("/accounts/{accountId}/unfreeze")
    public ResponseEntity<AdminAccountResponse> unfreezeAccount(
            @PathVariable Long accountId) {
        return ResponseEntity.ok(accountService.unfreezeAccount(accountId));
    }

    /**
     * Bounded compatibility endpoint for legacy array callers (returns at most
     * the 100 newest transactions). UI clients must use
     * {@code /api/admin/transactions/paged}.
     */
    @Deprecated(since = "phase-3")
    @GetMapping("/transactions")
    public ResponseEntity<List<AdminTransactionResponse>> getTransactions() {
        return ResponseEntity.ok(dashboardService.getTransactions());
    }

    @GetMapping("/transactions/paged")
    public ResponseEntity<Page<AdminTransactionResponse>> getTransactionsPaged(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) TransactionType type,
            @RequestParam(required = false) TransactionStatus status,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "DESC") Sort.Direction sortDir) {
        Pageable pageable = PageRequest.of(
                Math.max(page, 0),
                Math.min(Math.max(size, 1), 100),
                Sort.by(
                        new Sort.Order(sortDir, "createdAt"),
                        new Sort.Order(sortDir, "transactionId")));
        return ResponseEntity.ok(
                dashboardService.getTransactionsPaged(
                        pageable, type, status, search));
    }

    @GetMapping("/transactions/summary")
    public ResponseEntity<AdminTransactionsSummaryResponse> getTransactionsSummary() {
        return ResponseEntity.ok(dashboardService.getTransactionsSummary());
    }
}
