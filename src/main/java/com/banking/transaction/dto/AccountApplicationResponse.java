
package com.banking.transaction.dto;

import com.banking.transaction.entity.AccountApplication;
import com.banking.transaction.entity.AccountApplicationStatus;
import com.banking.transaction.entity.AccountType;

import java.time.LocalDateTime;

public record AccountApplicationResponse(
        Long applicationId,
        Long customerId,
        AccountType accountType,
        AccountApplicationStatus status,
        String rejectionReason,
        LocalDateTime reviewedAt,
        LocalDateTime createdAt
) {
    public static AccountApplicationResponse from(
            AccountApplication application) {

        return new AccountApplicationResponse(
                application.getApplicationId(),
                application.getCustomer().getCustomerId(),
                application.getAccountType(),
                application.getStatus(),
                application.getRejectionReason(),
                application.getReviewedAt(),
                application.getCreatedAt()
        );
    }
}
