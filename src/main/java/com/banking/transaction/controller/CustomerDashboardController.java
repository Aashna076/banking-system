package com.banking.transaction.controller;

import com.banking.transaction.dto.CustomerDashboardResponse;
import com.banking.transaction.entity.Customer;
import com.banking.transaction.service.AuthenticatedCustomerService;
import com.banking.transaction.service.CustomerDashboardService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/customer")
public class CustomerDashboardController {

    private final AuthenticatedCustomerService authenticatedCustomerService;
    private final CustomerDashboardService dashboardService;

    public CustomerDashboardController(
            AuthenticatedCustomerService authenticatedCustomerService,
            CustomerDashboardService dashboardService) {
        this.authenticatedCustomerService = authenticatedCustomerService;
        this.dashboardService = dashboardService;
    }

    @GetMapping("/dashboard")
    public ResponseEntity<CustomerDashboardResponse> getDashboard(
            Authentication authentication) {
        Customer customer = authenticatedCustomerService
                .getAuthenticatedCustomer(authentication);
        return ResponseEntity.ok(dashboardService.getDashboard(customer));
    }
}
