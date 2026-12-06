package com.banking.transaction.dto;

import java.util.List;

public record CustomerDashboardResponse(
        Long customerId,
        String firstName,
        String lastName,
        String fullName,
        String email,
        String phone,
        List<CustomerAccountResponse> accounts,
        List<CustomerTransactionResponse> recentTransactions
) {}
