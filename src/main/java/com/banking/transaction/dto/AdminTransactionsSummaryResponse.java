package com.banking.transaction.dto;

import java.math.BigDecimal;

public record AdminTransactionsSummaryResponse(
        long totalTransactions,
        long successfulTransactions,
        long failedTransactions,
        long pendingTransactions,
        long rejectedTransactions,
        BigDecimal totalSuccessfulAmount
) {}
