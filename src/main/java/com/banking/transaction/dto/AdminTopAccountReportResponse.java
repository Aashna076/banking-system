package com.banking.transaction.dto;

import java.math.BigDecimal;

public record AdminTopAccountReportResponse(
        int rank,
        Long accountId,
        String accountNumber,
        String accountType,
        String accountStatus,
        Long customerId,
        String customerName,
        long transactionCount,
        BigDecimal totalAmount,
        String statusScope
) {
}
