package com.banking.transaction.service;

import com.banking.transaction.dto.AdminAccountResponse;
import com.banking.transaction.dto.AdminCustomerResponse;
import com.banking.transaction.dto.AdminDashboardResponse;
import com.banking.transaction.dto.AdminTransactionResponse;
import com.banking.transaction.entity.AccountApplicationStatus;
import com.banking.transaction.entity.TransactionStatus;
import com.banking.transaction.repository.AccountApplicationRepository;
import com.banking.transaction.repository.AccountRepository;
import com.banking.transaction.repository.CustomerRepository;
import com.banking.transaction.repository.TransactionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@Transactional(readOnly = true)
public class AdminDashboardService {

    private final CustomerRepository customerRepository;
    private final AccountRepository accountRepository;
    private final TransactionRepository transactionRepository;
    private final AccountApplicationRepository applicationRepository;

    public AdminDashboardService(
            CustomerRepository customerRepository,
            AccountRepository accountRepository,
            TransactionRepository transactionRepository,
            AccountApplicationRepository applicationRepository) {
        this.customerRepository = customerRepository;
        this.accountRepository = accountRepository;
        this.transactionRepository = transactionRepository;
        this.applicationRepository = applicationRepository;
    }

    public AdminDashboardResponse getDashboard() {
        return new AdminDashboardResponse(
                customerRepository.count(),
                accountRepository.count(),
                transactionRepository.count(),
                applicationRepository.countByStatus(
                        AccountApplicationStatus.PENDING),
                applicationRepository.countByStatus(
                        AccountApplicationStatus.APPROVED),
                applicationRepository.countByStatus(
                        AccountApplicationStatus.REJECTED),
                transactionRepository.countByStatus(TransactionStatus.SUCCESS),
                transactionRepository.countByStatus(TransactionStatus.FAILED),
                transactionRepository.countByStatus(TransactionStatus.PENDING),
                transactionRepository.countByStatus(TransactionStatus.REJECTED)
        );
    }

    public List<AdminCustomerResponse> getCustomers() {
        return customerRepository.findAll().stream()
                .map(customer -> AdminCustomerResponse.from(
                        customer,
                        accountRepository
                                .findByCustomerCustomerId(
                                        customer.getCustomerId())
                                .size()))
                .toList();
    }

    public List<AdminAccountResponse> getAccounts() {
        return accountRepository.findAll().stream()
                .map(AdminAccountResponse::from)
                .toList();
    }

    public List<AdminTransactionResponse> getTransactions() {
        return transactionRepository.findAllByOrderByCreatedAtDesc().stream()
                .map(AdminTransactionResponse::from)
                .toList();
    }
}
