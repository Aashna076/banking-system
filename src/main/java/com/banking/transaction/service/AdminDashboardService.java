package com.banking.transaction.service;

import com.banking.transaction.dto.AdminAccountResponse;
import com.banking.transaction.dto.AdminAccountsSummaryResponse;
import com.banking.transaction.dto.AdminCustomerResponse;
import com.banking.transaction.dto.AdminDashboardResponse;
import com.banking.transaction.dto.AdminTransactionResponse;
import com.banking.transaction.dto.AdminTransactionsSummaryResponse;
import com.banking.transaction.entity.AccountApplicationStatus;
import com.banking.transaction.entity.AccountStatus;
import com.banking.transaction.entity.TransactionStatus;
import com.banking.transaction.entity.TransactionType;
import com.banking.transaction.exception.InvalidTransactionException;
import com.banking.transaction.repository.AccountApplicationRepository;
import com.banking.transaction.repository.AccountRepository;
import com.banking.transaction.repository.CustomerRepository;
import com.banking.transaction.repository.TransactionRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
public class AdminDashboardService {

    static final int LEGACY_LIST_LIMIT = 100;

    private final CustomerRepository customerRepository;
    private final AccountRepository accountRepository;
    private final TransactionRepository transactionRepository;
    private final AccountApplicationRepository applicationRepository;

    public AdminDashboardService(
            CustomerRepository customerRepository,
            AccountRepository accountRepository,
            TransactionRepository transactionRepository,
            AccountApplicationRepository applicationRepository) {
        this.customerRepository = customerRepository;
        this.accountRepository = accountRepository;
        this.transactionRepository = transactionRepository;
        this.applicationRepository = applicationRepository;
    }

    public AdminDashboardResponse getDashboard() {
        Map<AccountApplicationStatus, Long> applicationCounts =
                getApplicationCountsByStatus();
        Map<TransactionStatus, Long> transactionCounts =
                getTransactionCountsByStatus();

        long pendingApplications = applicationCounts.getOrDefault(
                AccountApplicationStatus.PENDING, 0L);
        long approvedApplications = applicationCounts.getOrDefault(
                AccountApplicationStatus.APPROVED, 0L);
        long rejectedApplications = applicationCounts.getOrDefault(
                AccountApplicationStatus.REJECTED, 0L);

        long successfulTransactions = transactionCounts.getOrDefault(
                TransactionStatus.SUCCESS, 0L);
        long failedTransactions = transactionCounts.getOrDefault(
                TransactionStatus.FAILED, 0L);
        long pendingTransactions = transactionCounts.getOrDefault(
                TransactionStatus.PENDING, 0L);
        long rejectedTransactions = transactionCounts.getOrDefault(
                TransactionStatus.REJECTED, 0L);
        long totalTransactions = successfulTransactions
                + failedTransactions
                + pendingTransactions
                + rejectedTransactions;

        return new AdminDashboardResponse(
                customerRepository.count(),
                accountRepository.count(),
                totalTransactions,
                pendingApplications,
                approvedApplications,
                rejectedApplications,
                successfulTransactions,
                failedTransactions,
                pendingTransactions,
                rejectedTransactions
        );
    }

    public List<AdminCustomerResponse> getCustomers() {
        Map<Long, Integer> accountCounts = accountRepository
                .countGroupedByCustomerId()
                .stream()
                .collect(Collectors.toMap(
                        row -> ((Number) row[0]).longValue(),
                        row -> ((Number) row[1]).intValue()));

        return customerRepository.findAll().stream()
                .map(customer -> AdminCustomerResponse.from(
                        customer,
                        accountCounts.getOrDefault(
                                customer.getCustomerId(), 0)))
                .toList();
    }

    /**
     * Bounded backward-compatible endpoint returning the newest 100 accounts
     * with customer details pre-fetched to prevent N+1 queries and unbounded
     * full-table loads. New callers should use {@link #getAccountsPaged}.
     */
    @Deprecated(since = "phase-3")
    public List<AdminAccountResponse> getAccounts() {
        Pageable bounded = PageRequest.of(
                0,
                LEGACY_LIST_LIMIT,
                Sort.by(
                        Sort.Order.desc("createdAt"),
                        Sort.Order.desc("accountId")));
        return accountRepository.findRecentWithCustomer(bounded).stream()
                .map(AdminAccountResponse::from)
                .toList();
    }

    public Page<AdminAccountResponse> getAccountsPaged(
            Pageable pageable,
            AccountStatus status,
            String search) {
        String normalizedSearch = normalizeSearch(search);
        Long accountIdSearch = parsePrefixedNumericId(
                normalizedSearch, "acc-");
        return accountRepository
                .findAdminAccounts(status, normalizedSearch, accountIdSearch,
                        pageable)
                .map(AdminAccountResponse::from);
    }

    public AdminAccountsSummaryResponse getAccountsSummary() {
        long activeCount = 0;
        long frozenCount = 0;
        long inactiveCount = 0;
        BigDecimal totalBalance = BigDecimal.ZERO;

        for (Object[] row : accountRepository.summarizeByStatus()) {
            AccountStatus status = (AccountStatus) row[0];
            long count = ((Number) row[1]).longValue();
            BigDecimal balance = row[2] == null
                    ? BigDecimal.ZERO
                    : (BigDecimal) row[2];
            totalBalance = totalBalance.add(balance);
            if (status == AccountStatus.ACTIVE) {
                activeCount = count;
            } else if (status == AccountStatus.FROZEN) {
                frozenCount = count;
            } else if (status == AccountStatus.INACTIVE) {
                inactiveCount = count;
            }
        }

        long totalAccounts = activeCount + frozenCount + inactiveCount;
        return new AdminAccountsSummaryResponse(
                totalAccounts,
                activeCount,
                frozenCount,
                inactiveCount,
                totalBalance);
    }

    /**
     * Bounded backward-compatible endpoint returning the newest 100 transactions
     * with account and customer details pre-fetched to prevent loading 200k+
     * rows with N+1 queries. New callers should use
     * {@link #getTransactionsPaged}.
     */
    @Deprecated(since = "phase-3")
    public List<AdminTransactionResponse> getTransactions() {
        return transactionRepository
                .findRecentWithDetails(PageRequest.of(0, LEGACY_LIST_LIMIT))
                .stream()
                .map(AdminTransactionResponse::from)
                .toList();
    }

    public Page<AdminTransactionResponse> getTransactionsPaged(
            Pageable pageable,
            TransactionType type,
            TransactionStatus status,
            String search) {
        String normalizedSearch = normalizeSearch(search);
        Long transactionIdSearch = parsePrefixedNumericId(
                normalizedSearch, "txn-");
        return transactionRepository
                .findAdminTransactions(
                        type,
                        status,
                        normalizedSearch,
                        transactionIdSearch,
                        pageable)
                .map(AdminTransactionResponse::from);
    }

    public AdminTransactionsSummaryResponse getTransactionsSummary() {
        Map<TransactionStatus, Long> counts = getTransactionCountsByStatus();
        long successful = counts.getOrDefault(TransactionStatus.SUCCESS, 0L);
        long failed = counts.getOrDefault(TransactionStatus.FAILED, 0L);
        long pending = counts.getOrDefault(TransactionStatus.PENDING, 0L);
        long rejected = counts.getOrDefault(TransactionStatus.REJECTED, 0L);
        BigDecimal totalSuccessfulAmount = transactionRepository
                .sumAmountByStatus(TransactionStatus.SUCCESS);
        if (totalSuccessfulAmount == null) {
            totalSuccessfulAmount = BigDecimal.ZERO;
        }
        return new AdminTransactionsSummaryResponse(
                successful + failed + pending + rejected,
                successful,
                failed,
                pending,
                rejected,
                totalSuccessfulAmount);
    }

    private Map<AccountApplicationStatus, Long> getApplicationCountsByStatus() {
        Map<AccountApplicationStatus, Long> counts =
                new EnumMap<>(AccountApplicationStatus.class);
        for (Object[] row : applicationRepository.countGroupedByStatus()) {
            counts.put(
                    (AccountApplicationStatus) row[0],
                    ((Number) row[1]).longValue());
        }
        return counts;
    }

    private Map<TransactionStatus, Long> getTransactionCountsByStatus() {
        Map<TransactionStatus, Long> counts =
                new EnumMap<>(TransactionStatus.class);
        for (Object[] row : transactionRepository.countGroupedByStatus()) {
            counts.put(
                    (TransactionStatus) row[0],
                    ((Number) row[1]).longValue());
        }
        return counts;
    }

    private String normalizeSearch(String search) {
        if (search == null || search.isBlank()) {
            return null;
        }
        String trimmed = search.trim().toLowerCase();
        if (trimmed.length() > 50) {
            throw new InvalidTransactionException(
                    "Search query must not exceed 50 characters");
        }
        return trimmed;
    }

    private Long parsePrefixedNumericId(String normalizedSearch, String prefix) {
        if (normalizedSearch == null) {
            return null;
        }
        String candidate = normalizedSearch.startsWith(prefix)
                ? normalizedSearch.substring(prefix.length())
                : normalizedSearch;
        if (candidate.isEmpty() || candidate.length() > 18) {
            return null;
        }
        for (int i = 0; i < candidate.length(); i++) {
            if (!Character.isDigit(candidate.charAt(i))) {
                return null;
            }
        }
        try {
            return Long.parseLong(candidate);
        } catch (NumberFormatException exception) {
            return null;
        }
    }
}
