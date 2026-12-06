
package com.banking.transaction.dto;

import com.banking.transaction.entity.AccountApplication;
import com.banking.transaction.entity.AccountApplicationStatus;
import com.banking.transaction.entity.AccountType;

import java.time.LocalDateTime;

public record AccountApplicationResponse(
        Long applicationId,
        String applicationReference,
        Long customerId,
        String customerName,
        String email,
        String phone,
        AccountType accountType,
        AccountApplicationStatus status,
        String accountNumber,
        String rejectionReason,
        LocalDateTime reviewedAt,
        LocalDateTime createdAt
) {
    public static AccountApplicationResponse from(
            AccountApplication application) {

        return new AccountApplicationResponse(
                application.getApplicationId(),
                application.getApplicationReference(),
                application.getCustomer().getCustomerId(),
                application.getCustomer().getFirstName() + " "
                        + application.getCustomer().getLastName(),
                application.getCustomer().getEmail(),
                application.getCustomer().getPhone(),
                application.getAccountType(),
                application.getStatus(),
                application.getAccount() == null
                        ? null : application.getAccount().getAccountNumber(),
                application.getRejectionReason(),
                application.getReviewedAt(),
                application.getCreatedAt()
        );
    }
}
