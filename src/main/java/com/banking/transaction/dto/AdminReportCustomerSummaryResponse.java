package com.banking.transaction.dto;

import java.time.LocalDateTime;

public record AdminReportCustomerSummaryResponse(
        Long customerId,
        String firstName,
        String lastName,
        String fullName,
        String email,
        String status,
        long accountCount,
        LocalDateTime createdAt
) {
}
