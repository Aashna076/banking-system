package com.banking.transaction.dto;

public record AdminDashboardResponse(
        long totalCustomers,
        long totalAccounts,
        long totalTransactions,
        long pendingApplications,
        long approvedApplications,
        long rejectedApplications,
        long successfulTransactions,
        long failedTransactions,
        long pendingTransactions,
        long rejectedTransactions
) {}
