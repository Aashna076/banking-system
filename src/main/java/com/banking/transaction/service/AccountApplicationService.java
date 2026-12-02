
package com.banking.transaction.service;

import com.banking.transaction.entity.Account;
import com.banking.transaction.entity.AccountApplication;
import com.banking.transaction.entity.AccountApplicationStatus;
import com.banking.transaction.entity.AccountStatus;
import com.banking.transaction.entity.AccountType;
import com.banking.transaction.entity.Customer;

import com.banking.transaction.repository.AccountApplicationRepository;
import com.banking.transaction.repository.AccountRepository;
import com.banking.transaction.repository.CustomerRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Service
public class AccountApplicationService {

    private final AccountApplicationRepository applicationRepository;
    private final CustomerRepository customerRepository;
    private final AccountRepository accountRepository;

    public AccountApplicationService(
            AccountApplicationRepository applicationRepository,
            CustomerRepository customerRepository,
            AccountRepository accountRepository) {

        this.applicationRepository = applicationRepository;
        this.customerRepository = customerRepository;
        this.accountRepository = accountRepository;
    }

    @Transactional
    public AccountApplication submitApplication(
            Long customerId,
            AccountType accountType) {

        Customer customer = customerRepository.findById(customerId)
                .orElseThrow(() ->
                        new IllegalArgumentException("Customer not found"));

        AccountApplication application = new AccountApplication();
        application.setCustomer(customer);
        application.setAccountType(accountType);
        application.setStatus(AccountApplicationStatus.PENDING);

        return applicationRepository.save(application);
    }

    @Transactional(readOnly = true)
    public List<AccountApplication> getCustomerApplications(
            Long customerId) {

        return applicationRepository
                .findByCustomerCustomerId(customerId);
    }

    @Transactional(readOnly = true)
    public List<AccountApplication> getPendingApplications() {

        return applicationRepository
                .findByStatus(AccountApplicationStatus.PENDING);
    }

    @Transactional
    public AccountApplication approveApplication(Long applicationId) {

        AccountApplication application =
                applicationRepository.findByIdForUpdate(applicationId)
                        .orElseThrow(() ->
                                new IllegalArgumentException(
                                        "Application not found"));

        if (application.getStatus() != AccountApplicationStatus.PENDING) {
            throw new IllegalStateException(
                    "Only pending applications can be approved");
        }

        Account account = new Account();
        account.setCustomer(application.getCustomer());
        account.setAccountType(application.getAccountType());
        account.setAccountNumber(generateUniqueAccountNumber());
        account.setBalance(BigDecimal.ZERO);
        account.setStatus(AccountStatus.ACTIVE);

        accountRepository.save(account);

        application.setStatus(AccountApplicationStatus.APPROVED);
        application.setRejectionReason(null);
        application.setReviewedAt(LocalDateTime.now());

        return applicationRepository.save(application);
    }

    @Transactional
    public AccountApplication rejectApplication(
            Long applicationId,
            String rejectionReason) {

        AccountApplication application =
                applicationRepository.findByIdForUpdate(applicationId)
                        .orElseThrow(() ->
                                new IllegalArgumentException(
                                        "Application not found"));

        if (application.getStatus() != AccountApplicationStatus.PENDING) {
            throw new IllegalStateException(
                    "Only pending applications can be rejected");
        }

        if (rejectionReason == null || rejectionReason.isBlank()) {
            throw new IllegalArgumentException(
                    "Rejection reason is required");
        }

        application.setStatus(AccountApplicationStatus.REJECTED);
        application.setRejectionReason(rejectionReason.trim());
        application.setReviewedAt(LocalDateTime.now());

        return applicationRepository.save(application);
    }

    private String generateUniqueAccountNumber() {

        String accountNumber;

        do {
            accountNumber = "10" +
                    UUID.randomUUID()
                            .toString()
                            .replace("-", "")
                            .substring(0, 14)
                            .toUpperCase();
        } while (accountRepository.existsByAccountNumber(accountNumber));

        return accountNumber;
    }
}
