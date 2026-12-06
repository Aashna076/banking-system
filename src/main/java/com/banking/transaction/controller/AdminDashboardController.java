package com.banking.transaction.controller;

import com.banking.transaction.dto.AdminAccountResponse;
import com.banking.transaction.dto.AdminCustomerResponse;
import com.banking.transaction.dto.AdminDashboardResponse;
import com.banking.transaction.dto.AdminTransactionResponse;
import com.banking.transaction.service.AdminDashboardService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/admin")
public class AdminDashboardController {

    private final AdminDashboardService dashboardService;

    public AdminDashboardController(AdminDashboardService dashboardService) {
        this.dashboardService = dashboardService;
    }

    @GetMapping("/dashboard")
    public ResponseEntity<AdminDashboardResponse> getDashboard() {
        return ResponseEntity.ok(dashboardService.getDashboard());
    }

    @GetMapping("/customers")
    public ResponseEntity<List<AdminCustomerResponse>> getCustomers() {
        return ResponseEntity.ok(dashboardService.getCustomers());
    }

    @GetMapping("/accounts")
    public ResponseEntity<List<AdminAccountResponse>> getAccounts() {
        return ResponseEntity.ok(dashboardService.getAccounts());
    }

    @GetMapping("/transactions")
    public ResponseEntity<List<AdminTransactionResponse>> getTransactions() {
        return ResponseEntity.ok(dashboardService.getTransactions());
    }
}
