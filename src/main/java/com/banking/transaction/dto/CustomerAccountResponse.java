package com.banking.transaction.dto;

import com.banking.transaction.entity.Account;
import java.math.BigDecimal;

public record CustomerAccountResponse(
        Long accountId,
        String accountNumber,
        String accountType,
        BigDecimal availableBalance,
        String accountStatus
) {
    public static CustomerAccountResponse from(Account account) {
        return new CustomerAccountResponse(
                account.getAccountId(),
                account.getAccountNumber(),
                account.getAccountType().name(),
                account.getBalance(),
                account.getStatus().name()
        );
    }
}
