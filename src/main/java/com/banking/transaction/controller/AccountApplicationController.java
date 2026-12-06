
package com.banking.transaction.controller;

import com.banking.transaction.dto.AccountApplicationRequest;
import com.banking.transaction.dto.AccountApplicationResponse;
import com.banking.transaction.entity.AccountApplication;
import com.banking.transaction.service.AccountApplicationService;
import com.banking.transaction.service.AuthenticatedCustomerService;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/customer/applications")
public class AccountApplicationController {

    private final AccountApplicationService applicationService;
    private final AuthenticatedCustomerService authenticatedCustomerService;

    public AccountApplicationController(
            AccountApplicationService applicationService,
            AuthenticatedCustomerService authenticatedCustomerService) {
        this.applicationService = applicationService;
        this.authenticatedCustomerService = authenticatedCustomerService;
    }

    @PostMapping
    public ResponseEntity<AccountApplicationResponse> submitApplication(
            @Valid @RequestBody AccountApplicationRequest request,
            Authentication authentication) {

        Long customerId = authenticatedCustomerService
                .getAuthenticatedCustomer(authentication)
                .getCustomerId();

        AccountApplication application =
                applicationService.submitApplication(
                        customerId,
                        request.accountType()
                );

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(AccountApplicationResponse.from(application));
    }

    @GetMapping
    public ResponseEntity<List<AccountApplicationResponse>> getMyApplications(
            Authentication authentication) {

        Long customerId = authenticatedCustomerService
                .getAuthenticatedCustomer(authentication)
                .getCustomerId();

        List<AccountApplicationResponse> applications =
                applicationService.getCustomerApplications(customerId)
                        .stream()
                        .map(AccountApplicationResponse::from)
                        .toList();

        return ResponseEntity.ok(applications);
    }
}
