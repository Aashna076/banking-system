package com.banking.transaction.service;

import com.banking.transaction.entity.Account;
import com.banking.transaction.entity.AccountApplication;
import com.banking.transaction.entity.AccountApplicationStatus;
import com.banking.transaction.entity.AccountStatus;
import com.banking.transaction.repository.AccountApplicationRepository;
import com.banking.transaction.repository.AccountRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Service
public class AccountNumberApprovalAttempt {

    private final AccountApplicationRepository applicationRepository;
    private final AccountRepository accountRepository;

    public AccountNumberApprovalAttempt(
            AccountApplicationRepository applicationRepository,
            AccountRepository accountRepository) {
        this.applicationRepository = applicationRepository;
        this.accountRepository = accountRepository;
    }

    @Transactional
    public AccountApplication approve(Long applicationId, String accountNumber) {
        AccountApplication application =
                applicationRepository.findByIdForUpdate(applicationId)
                        .orElseThrow(() -> new IllegalArgumentException(
                                "Application not found"));

        if (application.getStatus() != AccountApplicationStatus.PENDING) {
            throw new IllegalStateException(
                    "Only pending applications can be approved");
        }

        Account account = new Account();
        account.setCustomer(application.getCustomer());
        account.setApplication(application);
        account.setAccountType(application.getAccountType());
        account.setAccountNumber(accountNumber);
        account.setBalance(BigDecimal.ZERO);
        account.setStatus(AccountStatus.ACTIVE);
        accountRepository.saveAndFlush(account);

        if (application.getCustomer() != null) {
            application.getCustomer().getEmail();
        }
        application.setAccount(account);
        application.setStatus(AccountApplicationStatus.APPROVED);
        application.setRejectionReason(null);
        application.setReviewedAt(LocalDateTime.now());
        return applicationRepository.save(application);
    }

    public boolean accountNumberExists(String accountNumber) {
        return accountRepository.existsByAccountNumber(accountNumber);
    }
}
