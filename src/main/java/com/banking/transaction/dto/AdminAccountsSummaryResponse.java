package com.banking.transaction.dto;

import java.math.BigDecimal;

public record AdminAccountsSummaryResponse(
        long totalAccounts,
        long activeAccounts,
        long frozenAccounts,
        long inactiveAccounts,
        BigDecimal totalBalance
) {}
