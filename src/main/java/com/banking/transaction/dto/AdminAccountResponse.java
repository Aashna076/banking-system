package com.banking.transaction.dto;

import com.banking.transaction.entity.Account;
import java.math.BigDecimal;
import java.time.LocalDateTime;

public record AdminAccountResponse(
        Long accountId,
        String accountNumber,
        Long customerId,
        String customerName,
        String accountType,
        BigDecimal balance,
        String status,
        LocalDateTime createdAt
) {
    public static AdminAccountResponse from(Account account) {
        return new AdminAccountResponse(
                account.getAccountId(),
                account.getAccountNumber(),
                account.getCustomer().getCustomerId(),
                account.getCustomer().getFirstName() + " "
                        + account.getCustomer().getLastName(),
                account.getAccountType().name(),
                account.getBalance(),
                account.getStatus().name(),
                account.getCreatedAt()
        );
    }
}
