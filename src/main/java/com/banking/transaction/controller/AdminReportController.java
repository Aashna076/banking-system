package com.banking.transaction.controller;

import com.banking.transaction.dto.AdminAccountThresholdReportResponse;
import com.banking.transaction.dto.AdminDailyTransactionReportResponse;
import com.banking.transaction.dto.AdminFailedTransactionReportResponse;
import com.banking.transaction.dto.AdminReportCustomerSummaryResponse;
import com.banking.transaction.dto.AdminTopAccountReportResponse;
import com.banking.transaction.dto.CustomerTransactionResponse;
import com.banking.transaction.entity.TransactionStatus;
import com.banking.transaction.entity.TransactionType;
import com.banking.transaction.exception.InvalidTransactionException;
import com.banking.transaction.service.AdminReportService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

/**
 * Read-only REST controller exposing the five assignment SQL reports under
 * {@code /api/admin/reports/**}; access is restricted to {@code ADMIN} by {@link com.banking.transaction.config.SecurityConfig}.
 */
@RestController
@RequestMapping("/api/admin/reports")
public class AdminReportController {

    private static final int MAX_PAGE_SIZE = 100;

    private final AdminReportService reportService;

    public AdminReportController(AdminReportService reportService) {
        this.reportService = reportService;
    }

    @GetMapping("/top-accounts")
    public ResponseEntity<List<AdminTopAccountReportResponse>> getTopAccounts(
            @RequestParam(defaultValue = "10") int limit) {
        return ResponseEntity.ok(reportService.getTopAccounts(limit));
    }

    @GetMapping("/failed-transactions")
    public ResponseEntity<Page<AdminFailedTransactionReportResponse>> getFailedTransactionsReport(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ResponseEntity.ok(
                reportService.getFailedTransactionsReport(
                        createPageable(page, size, Sort.unsorted())));
    }

    @GetMapping("/daily-transaction-summary")
    public ResponseEntity<Page<AdminDailyTransactionReportResponse>> getDailyTransactionSummary(
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) TransactionType type,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ResponseEntity.ok(
                reportService.getDailyTransactionSummary(
                        startDate,
                        endDate,
                        type,
                        createPageable(page, size, Sort.unsorted())));
    }

    @GetMapping("/accounts-above-threshold")
    public ResponseEntity<Page<AdminAccountThresholdReportResponse>> getAccountsAboveThreshold(
            @RequestParam(defaultValue = "10") long minTransactions,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ResponseEntity.ok(
                reportService.getAccountsAboveThreshold(
                        minTransactions,
                        createPageable(page, size, Sort.unsorted())));
    }

    @GetMapping("/customers/search")
    public ResponseEntity<List<AdminReportCustomerSummaryResponse>> searchCustomers(
            @RequestParam(required = false) String query,
            @RequestParam(defaultValue = "20") int limit) {
        return ResponseEntity.ok(reportService.searchCustomers(query, limit));
    }

    @GetMapping("/customers/{customerId}/transactions")
    public ResponseEntity<Page<CustomerTransactionResponse>> getCustomerTransactions(
            @PathVariable Long customerId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) TransactionType type,
            @RequestParam(required = false) TransactionStatus status,
            @RequestParam(required = false) String reference,
            @RequestParam(defaultValue = "DESC") Sort.Direction sortDir) {
        Pageable pageable = createPageable(
                page,
                size,
                Sort.by(
                        new Sort.Order(sortDir, "createdAt"),
                        new Sort.Order(sortDir, "transactionId")));
        return ResponseEntity.ok(
                reportService.getCustomerTransactions(
                        customerId, pageable, type, status, reference));
    }

    private Pageable createPageable(int page, int size, Sort sort) {
        if (page < 0) {
            throw new InvalidTransactionException(
                    "Page index must be 0 or greater.");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new InvalidTransactionException(
                    "Page size must be between 1 and " + MAX_PAGE_SIZE + ".");
        }
        return PageRequest.of(page, size, sort);
    }
}
