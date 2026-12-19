package com.banking.transaction.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

public record AdminDailyTransactionReportResponse(
        LocalDate transactionDate,
        String transactionType,
        long transactionCount,
        BigDecimal totalAmount
) {
}
