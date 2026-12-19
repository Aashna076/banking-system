package com.banking.transaction.dto;

import com.banking.transaction.entity.Transaction;
import java.math.BigDecimal;
import java.time.LocalDateTime;

public record CustomerTransactionResponse(
        Long transactionId,
        String transactionReference,
        String transactionType,
        BigDecimal amount,
        String status,
        String failureReason,
        String fromAccountNumber,
        String toAccountNumber,
        LocalDateTime createdAt
) {
    public static CustomerTransactionResponse from(Transaction transaction) {
        return new CustomerTransactionResponse(
                transaction.getTransactionId(),
                transaction.getTransactionReference(),
                transaction.getTransactionType().name(),
                transaction.getAmount(),
                transaction.getStatus().name(),
                transaction.getFailureReason(),
                transaction.getFromAccount() == null
                        ? null : transaction.getFromAccount().getAccountNumber(),
                transaction.getToAccount() == null
                        ? null : transaction.getToAccount().getAccountNumber(),
                transaction.getCreatedAt()
        );
    }
}
