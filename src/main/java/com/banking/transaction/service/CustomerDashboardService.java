package com.banking.transaction.service;

import com.banking.transaction.dto.CustomerAccountResponse;
import com.banking.transaction.dto.CustomerDashboardResponse;
import com.banking.transaction.dto.CustomerTransactionResponse;
import com.banking.transaction.entity.Customer;
import com.banking.transaction.repository.AccountRepository;
import com.banking.transaction.repository.TransactionRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CustomerDashboardService {

    private final AccountRepository accountRepository;
    private final TransactionRepository transactionRepository;

    public CustomerDashboardService(
            AccountRepository accountRepository,
            TransactionRepository transactionRepository) {
        this.accountRepository = accountRepository;
        this.transactionRepository = transactionRepository;
    }

    @Transactional(readOnly = true)
    public CustomerDashboardResponse getDashboard(Customer customer) {
        var accounts = accountRepository
                .findByCustomerCustomerId(customer.getCustomerId())
                .stream()
                .map(CustomerAccountResponse::from)
                .toList();

        var recentTransactions = transactionRepository
                .findByCustomerId(
                        customer.getCustomerId(),
                        PageRequest.of(
                                0,
                                1,
                                Sort.by(
                                        Sort.Order.desc("createdAt"),
                                        Sort.Order.desc("transactionId"))))
                .stream()
                .map(CustomerTransactionResponse::from)
                .toList();

        return new CustomerDashboardResponse(
                customer.getCustomerId(),
                customer.getFirstName(),
                customer.getLastName(),
                customer.getFirstName() + " " + customer.getLastName(),
                customer.getEmail(),
                customer.getPhone(),
                accounts,
                recentTransactions
        );
    }
}
