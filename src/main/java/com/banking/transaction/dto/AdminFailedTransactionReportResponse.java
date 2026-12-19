package com.banking.transaction.dto;

import java.math.BigDecimal;

public record AdminFailedTransactionReportResponse(
        String status,
        String errorCategory,
        String failureReason,
        long transactionCount,
        BigDecimal totalAmount
) {
}
