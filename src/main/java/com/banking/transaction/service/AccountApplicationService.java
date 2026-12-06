
package com.banking.transaction.service;

import com.banking.transaction.entity.AccountApplication;
import com.banking.transaction.entity.AccountApplicationStatus;
import com.banking.transaction.entity.AccountType;
import com.banking.transaction.entity.Customer;

import com.banking.transaction.repository.AccountApplicationRepository;
import com.banking.transaction.repository.CustomerRepository;

import org.springframework.stereotype.Service;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;
import java.time.LocalDateTime;

@Service
public class AccountApplicationService {

    private static final int MAX_ACCOUNT_NUMBER_ATTEMPTS = 5;

    private final AccountApplicationRepository applicationRepository;
    private final CustomerRepository customerRepository;
    private final AccountNumberApprovalAttempt approvalAttempt;

    public AccountApplicationService(
            AccountApplicationRepository applicationRepository,
            CustomerRepository customerRepository,
            AccountNumberApprovalAttempt approvalAttempt) {

        this.applicationRepository = applicationRepository;
        this.customerRepository = customerRepository;
        this.approvalAttempt = approvalAttempt;
    }

    @Transactional
    public AccountApplication submitApplication(
            Long customerId,
            AccountType accountType) {

        Customer customer = customerRepository.findById(customerId)
                .orElseThrow(() ->
                        new IllegalArgumentException("Customer not found"));

        if (!applicationRepository
                .findByCustomerCustomerIdAndStatus(
                        customerId,
                        AccountApplicationStatus.PENDING)
                .isEmpty()) {
            throw new IllegalStateException(
                    "A pending account application already exists");
        }

        AccountApplication application = new AccountApplication();
        application.setCustomer(customer);
        application.setAccountType(accountType);
        application.setStatus(AccountApplicationStatus.PENDING);
        application.setApplicationReference(
                generateUniqueApplicationReference());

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

    public AccountApplication approveApplication(Long applicationId) {
        AccountApplication currentApplication =
                applicationRepository.findById(applicationId)
                        .orElseThrow(() -> new IllegalArgumentException(
                                "Application not found"));
        if (currentApplication.getStatus()
                != AccountApplicationStatus.PENDING) {
            throw new IllegalStateException(
                    "Only pending applications can be approved");
        }

        for (int attempt = 0; attempt < MAX_ACCOUNT_NUMBER_ATTEMPTS; attempt++) {
            String accountNumber = generateUniqueAccountNumber();
            if (approvalAttempt.accountNumberExists(accountNumber)) {
                continue;
            }
            try {
                return approvalAttempt.approve(applicationId, accountNumber);
            } catch (DataIntegrityViolationException exception) {
                if (!approvalAttempt.accountNumberExists(accountNumber)) {
                    throw exception;
                }
            }
        }

        throw new IllegalStateException(
                "Could not generate a unique account number after retries");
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

        if (application.getCustomer() != null) {
            application.getCustomer().getEmail();
        }
        application.setStatus(AccountApplicationStatus.REJECTED);
        application.setRejectionReason(rejectionReason.trim());
        application.setReviewedAt(LocalDateTime.now());

        return applicationRepository.save(application);
    }

    private String generateUniqueAccountNumber() {
        return "10" + UUID.randomUUID().toString().replace("-", "")
                .substring(0, 14).toUpperCase();
    }

    private String generateUniqueApplicationReference() {
        for (int attempt = 0; attempt < MAX_ACCOUNT_NUMBER_ATTEMPTS; attempt++) {
            String reference = "APP-" + UUID.randomUUID()
                    .toString().replace("-", "").toUpperCase();
            if (!applicationRepository.existsByApplicationReference(reference)) {
                return reference;
            }
        }
        throw new IllegalStateException(
                "Could not generate a unique application reference after retries");
    }
}
