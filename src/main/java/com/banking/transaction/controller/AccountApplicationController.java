
package com.banking.transaction.controller;

import com.banking.transaction.dto.AccountApplicationRequest;
import com.banking.transaction.dto.AccountApplicationResponse;
import com.banking.transaction.entity.AccountApplication;
import com.banking.transaction.entity.User;
import com.banking.transaction.repository.UserRepository;
import com.banking.transaction.service.AccountApplicationService;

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
    private final UserRepository userRepository;

    public AccountApplicationController(
            AccountApplicationService applicationService,
            UserRepository userRepository) {
        this.applicationService = applicationService;
        this.userRepository = userRepository;
    }

    private Long getAuthenticatedCustomerId(Authentication authentication) {

        User user = userRepository.findByEmail(authentication.getName())
                .orElseThrow(() ->
                        new IllegalArgumentException("User not found"));

        if (user.getCustomer() == null) {
            throw new IllegalStateException(
                    "No customer profile linked to this user");
        }

        return user.getCustomer().getCustomerId();
    }

    @PostMapping
    public ResponseEntity<AccountApplicationResponse> submitApplication(
            @Valid @RequestBody AccountApplicationRequest request,
            Authentication authentication) {

        Long customerId = getAuthenticatedCustomerId(authentication);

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

        Long customerId = getAuthenticatedCustomerId(authentication);

        List<AccountApplicationResponse> applications =
                applicationService.getCustomerApplications(customerId)
                        .stream()
                        .map(AccountApplicationResponse::from)
                        .toList();

        return ResponseEntity.ok(applications);
    }
}
