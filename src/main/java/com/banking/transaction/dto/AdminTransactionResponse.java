package com.banking.transaction.dto;

import com.banking.transaction.entity.Transaction;
import java.math.BigDecimal;
import java.time.LocalDateTime;

public record AdminTransactionResponse(
        Long transactionId,
        String transactionReference,
        String transactionType,
        BigDecimal amount,
        String status,
        String failureReason,
        String fromAccountNumber,
        String toAccountNumber,
        String customerName,
        LocalDateTime createdAt
) {
    public static AdminTransactionResponse from(Transaction transaction) {
        var sourceAccount = transaction.getFromAccount();
        var destinationAccount = transaction.getToAccount();
        var account = sourceAccount != null ? sourceAccount : destinationAccount;

        return new AdminTransactionResponse(
                transaction.getTransactionId(),
                transaction.getTransactionReference(),
                transaction.getTransactionType().name(),
                transaction.getAmount(),
                transaction.getStatus().name(),
                transaction.getFailureReason(),
                sourceAccount == null ? null : sourceAccount.getAccountNumber(),
                destinationAccount == null ? null : destinationAccount.getAccountNumber(),
                account == null ? null
                        : account.getCustomer().getFirstName() + " "
                        + account.getCustomer().getLastName(),
                transaction.getCreatedAt()
        );
    }
}
