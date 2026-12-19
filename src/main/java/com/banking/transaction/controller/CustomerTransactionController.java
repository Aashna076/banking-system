package com.banking.transaction.controller;

import com.banking.transaction.dto.CustomerTransactionResponse;
import com.banking.transaction.dto.TransactionRequest;
import com.banking.transaction.dto.TransferRequest;
import com.banking.transaction.entity.Customer;
import com.banking.transaction.entity.TransactionStatus;
import com.banking.transaction.entity.TransactionType;
import com.banking.transaction.service.AuthenticatedCustomerService;
import com.banking.transaction.service.CustomerTransactionService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/customer/transactions")
public class CustomerTransactionController {

    private final AuthenticatedCustomerService authenticatedCustomerService;
    private final CustomerTransactionService transactionService;

    public CustomerTransactionController(
            AuthenticatedCustomerService authenticatedCustomerService,
            CustomerTransactionService transactionService) {
        this.authenticatedCustomerService = authenticatedCustomerService;
        this.transactionService = transactionService;
    }

    @PostMapping("/deposit")
    public ResponseEntity<CustomerTransactionResponse> deposit(
            @Valid @RequestBody TransactionRequest request,
            Authentication authentication) {
        Customer customer = getAuthenticatedCustomer(authentication);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(transactionService.deposit(
                        customer.getCustomerId(), request));
    }

    @PostMapping("/withdraw")
    public ResponseEntity<CustomerTransactionResponse> withdraw(
            @Valid @RequestBody TransactionRequest request,
            Authentication authentication) {
        Customer customer = getAuthenticatedCustomer(authentication);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(transactionService.withdraw(
                        customer.getCustomerId(), request));
    }

    @PostMapping("/transfer")
    public ResponseEntity<CustomerTransactionResponse> transfer(
            @Valid @RequestBody TransferRequest request,
            Authentication authentication) {
        Customer customer = getAuthenticatedCustomer(authentication);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(transactionService.transfer(
                        customer.getCustomerId(), request));
    }

    @GetMapping
    public ResponseEntity<Page<CustomerTransactionResponse>> getHistory(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) TransactionType type,
            @RequestParam(required = false) TransactionStatus status,
            @RequestParam(required = false) String reference,
            Authentication authentication) {
        Customer customer = getAuthenticatedCustomer(authentication);
        Pageable pageable = PageRequest.of(
                Math.max(page, 0),
                Math.min(Math.max(size, 1), 100),
                Sort.by(
                        Sort.Order.desc("createdAt"),
                        Sort.Order.desc("transactionId")));
        return ResponseEntity.ok(
                transactionService.getHistory(
                        customer.getCustomerId(),
                        pageable,
                        type,
                        status,
                        reference));
    }

    private Customer getAuthenticatedCustomer(Authentication authentication) {
        return authenticatedCustomerService.getAuthenticatedCustomer(authentication);
    }
}
