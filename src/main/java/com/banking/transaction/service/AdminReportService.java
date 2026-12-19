package com.banking.transaction.service;

import com.banking.transaction.dto.AdminAccountThresholdReportResponse;
import com.banking.transaction.dto.AdminDailyTransactionReportResponse;
import com.banking.transaction.dto.AdminFailedTransactionReportResponse;
import com.banking.transaction.dto.AdminReportCustomerSummaryResponse;
import com.banking.transaction.dto.AdminTopAccountReportResponse;
import com.banking.transaction.dto.CustomerTransactionResponse;
import com.banking.transaction.entity.TransactionStatus;
import com.banking.transaction.entity.TransactionType;
import com.banking.transaction.exception.CustomerNotFoundException;
import com.banking.transaction.exception.InvalidTransactionException;
import com.banking.transaction.repository.CustomerRepository;
import com.banking.transaction.repository.TransactionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * Read-only analytical service backing the five Admin Panel SQL reports.
 * All queries bind named parameters and execute inside read-only transactions.
 */
@Service
@Transactional(readOnly = true)
public class AdminReportService {

    private static final Logger LOGGER =
            LoggerFactory.getLogger(AdminReportService.class);

    static final int DEFAULT_TOP_ACCOUNTS_LIMIT = 10;
    static final int MAX_TOP_ACCOUNTS_LIMIT = 50;
    static final int DEFAULT_DAILY_WINDOW_DAYS = 29;
    static final long MAX_DAILY_RANGE_DAYS = 366;
    static final long MAX_THRESHOLD_VALUE = 1_000_000L;
    static final int DEFAULT_CUSTOMER_SEARCH_LIMIT = 20;
    static final int MAX_CUSTOMER_SEARCH_LIMIT = 50;
    static final String TOP_ACCOUNTS_STATUS_SCOPE = "SUCCESS";

    private final TransactionRepository transactionRepository;
    private final CustomerRepository customerRepository;

    public AdminReportService(
            TransactionRepository transactionRepository,
            CustomerRepository customerRepository) {
        this.transactionRepository = transactionRepository;
        this.customerRepository = customerRepository;
    }

    /** Report 1: Top accounts ranked by settled {@code SUCCESS} transaction count. */
    public List<AdminTopAccountReportResponse> getTopAccounts(int limit) {
        long startTime = System.nanoTime();
        if (limit < 1) {
            LOGGER.warn("operation=REPORT_TOP_ACCOUNTS limit={} result=REJECTED", limit);
            throw new InvalidTransactionException(
                    "Top-accounts limit must be at least 1.");
        }
        int boundedLimit = Math.min(limit, MAX_TOP_ACCOUNTS_LIMIT);
        List<Object[]> rows = transactionRepository
                .findTopAccountsByTransactionVolume(boundedLimit);

        List<AdminTopAccountReportResponse> results = new ArrayList<>(rows.size());
        for (int index = 0; index < rows.size(); index++) {
            Object[] row = rows.get(index);
            results.add(new AdminTopAccountReportResponse(
                    index + 1,
                    toLong(row[0]),
                    toStringValue(row[1]),
                    toStringValue(row[2]),
                    toStringValue(row[3]),
                    toLong(row[4]),
                    toStringValue(row[5]),
                    toLongValue(row[6]),
                    toBigDecimal(row[7]),
                    TOP_ACCOUNTS_STATUS_SCOPE));
        }
        LOGGER.info(
                "operation=REPORT_TOP_ACCOUNTS limit={} rows={} result=SUCCESS durationMs={}",
                boundedLimit,
                results.size(),
                elapsedMillis(startTime));
        return results;
    }

    /** Report 2: Server-paginated {@code FAILED} and {@code REJECTED} reason groups. */
    public Page<AdminFailedTransactionReportResponse> getFailedTransactionsReport(
            Pageable pageable) {
        long startTime = System.nanoTime();
        Page<AdminFailedTransactionReportResponse> result = paginateReport(
                pageable,
                transactionRepository::countFailedTransactionsGroupedByReason,
                () -> transactionRepository
                        .findFailedTransactionsGroupedByReasonPaged(
                                pageable.getPageSize(), pageable.getOffset()),
                row -> new AdminFailedTransactionReportResponse(
                        toStringValue(row[0]),
                        toStringValue(row[1]),
                        toStringValue(row[2]),
                        toLongValue(row[3]),
                        toBigDecimal(row[4])));
        LOGGER.info(
                "operation=REPORT_FAILED_TRANSACTIONS page={} size={} totalElements={} "
                        + "rows={} result=SUCCESS durationMs={}",
                result.getNumber(),
                result.getSize(),
                result.getTotalElements(),
                result.getNumberOfElements(),
                elapsedMillis(startTime));
        return result;
    }

    /** Report 3: Server-paginated daily settled totals grouped by date and type. */
    public Page<AdminDailyTransactionReportResponse> getDailyTransactionSummary(
            LocalDate startDate,
            LocalDate endDate,
            TransactionType transactionType,
            Pageable pageable) {
        long startTime = System.nanoTime();
        LocalDate resolvedEnd;
        LocalDate resolvedStart;

        if (startDate == null && endDate == null) {
            resolvedEnd = LocalDate.now();
            resolvedStart = resolvedEnd.minusDays(DEFAULT_DAILY_WINDOW_DAYS);
        } else if (startDate == null) {
            resolvedEnd = endDate;
            resolvedStart = resolvedEnd.minusDays(DEFAULT_DAILY_WINDOW_DAYS);
        } else if (endDate == null) {
            resolvedStart = startDate;
            resolvedEnd = startDate.plusDays(DEFAULT_DAILY_WINDOW_DAYS);
        } else {
            resolvedStart = startDate;
            resolvedEnd = endDate;
        }

        if (resolvedStart.isAfter(resolvedEnd)) {
            LOGGER.warn(
                    "operation=REPORT_DAILY_SUMMARY startDate={} endDate={} result=REJECTED "
                            + "reason=inverted_date_range",
                    resolvedStart,
                    resolvedEnd);
            throw new InvalidTransactionException(
                    "Start date must not be after end date.");
        }
        if (ChronoUnit.DAYS.between(resolvedStart, resolvedEnd)
                > MAX_DAILY_RANGE_DAYS) {
            LOGGER.warn(
                    "operation=REPORT_DAILY_SUMMARY startDate={} endDate={} result=REJECTED "
                            + "reason=date_range_exceeds_limit",
                    resolvedStart,
                    resolvedEnd);
            throw new InvalidTransactionException(
                    "Date range must not exceed " + MAX_DAILY_RANGE_DAYS
                            + " days.");
        }

        // Half-open [start 00:00, nextDay 00:00) captures full endDate timestamps
        // without wrapping created_at inside SQL DATE() functions in the WHERE clause.
        LocalDateTime startTimestamp = resolvedStart.atStartOfDay();
        LocalDateTime endExclusiveTimestamp = resolvedEnd.plusDays(1).atStartOfDay();
        String typeFilter = transactionType == null
                ? null
                : transactionType.name();

        Page<AdminDailyTransactionReportResponse> result = paginateReport(
                pageable,
                () -> transactionRepository.countDailyTransactionSummary(
                        startTimestamp, endExclusiveTimestamp, typeFilter),
                () -> transactionRepository.findDailyTransactionSummaryPaged(
                        startTimestamp,
                        endExclusiveTimestamp,
                        typeFilter,
                        pageable.getPageSize(),
                        pageable.getOffset()),
                row -> new AdminDailyTransactionReportResponse(
                        toLocalDate(row[0]),
                        toStringValue(row[1]),
                        toLongValue(row[2]),
                        toBigDecimal(row[3])));
        LOGGER.info(
                "operation=REPORT_DAILY_SUMMARY startDate={} endDate={} type={} "
                        + "page={} size={} totalElements={} rows={} result=SUCCESS durationMs={}",
                resolvedStart,
                resolvedEnd,
                typeFilter == null ? "ALL" : typeFilter,
                result.getNumber(),
                result.getSize(),
                result.getTotalElements(),
                result.getNumberOfElements(),
                elapsedMillis(startTime));
        return result;
    }

    /** Report 4: Server-paginated accounts strictly exceeding N unique transactions. */
    public Page<AdminAccountThresholdReportResponse> getAccountsAboveThreshold(
            long minTransactions,
            Pageable pageable) {
        long startTime = System.nanoTime();
        if (minTransactions < 0 || minTransactions > MAX_THRESHOLD_VALUE) {
            LOGGER.warn(
                    "operation=REPORT_ABOVE_THRESHOLD minTransactions={} result=REJECTED",
                    minTransactions);
            throw new InvalidTransactionException(
                    "Transaction threshold N must be between 0 and "
                            + MAX_THRESHOLD_VALUE + ".");
        }

        Page<AdminAccountThresholdReportResponse> result = paginateReport(
                pageable,
                () -> transactionRepository
                        .countAccountsAboveTransactionThreshold(minTransactions),
                () -> transactionRepository
                        .findAccountsAboveTransactionThresholdPaged(
                                minTransactions,
                                pageable.getPageSize(),
                                pageable.getOffset()),
                row -> new AdminAccountThresholdReportResponse(
                        toLong(row[0]),
                        toStringValue(row[1]),
                        toStringValue(row[2]),
                        toStringValue(row[3]),
                        toLong(row[4]),
                        toStringValue(row[5]),
                        toLongValue(row[6]),
                        toBigDecimal(row[7])));
        LOGGER.info(
                "operation=REPORT_ABOVE_THRESHOLD minTransactions={} page={} size={} "
                        + "totalElements={} rows={} result=SUCCESS durationMs={}",
                minTransactions,
                result.getNumber(),
                result.getSize(),
                result.getTotalElements(),
                result.getNumberOfElements(),
                elapsedMillis(startTime));
        return result;
    }

    private <T> Page<T> paginateReport(
            Pageable pageable,
            LongSupplier countSupplier,
            Supplier<List<Object[]>> pageRowsSupplier,
            Function<Object[], T> rowMapper) {
        long total = countSupplier.getAsLong();
        if (total == 0) {
            return Page.empty(pageable);
        }
        // Return an empty page slice cleanly when offset exceeds total grouped rows.
        if (pageable.getOffset() >= total) {
            return new PageImpl<>(List.of(), pageable, total);
        }
        List<T> content = pageRowsSupplier.get().stream()
                .map(rowMapper)
                .toList();
        return new PageImpl<>(content, pageable, total);
    }

    /** Bounded customer search for Report 5 (omits credentials, tokens, and phone). */
    public List<AdminReportCustomerSummaryResponse> searchCustomers(
            String query,
            int limit) {
        long startTime = System.nanoTime();
        if (limit < 1) {
            throw new InvalidTransactionException(
                    "Customer search limit must be at least 1.");
        }
        String normalizedQuery = normalizeSearch(query, 100);
        Long customerIdSearch = parsePrefixedCustomerId(normalizedQuery);
        int boundedLimit = Math.min(limit, MAX_CUSTOMER_SEARCH_LIMIT);

        List<AdminReportCustomerSummaryResponse> results = customerRepository
                .searchForReports(
                        normalizedQuery,
                        customerIdSearch,
                        PageRequest.of(0, boundedLimit))
                .stream()
                .map(row -> {
                    String firstName = toStringValue(row[1]);
                    String lastName = toStringValue(row[2]);
                    return new AdminReportCustomerSummaryResponse(
                            toLong(row[0]),
                            firstName,
                            lastName,
                            (firstName + " " + lastName).trim(),
                            toStringValue(row[3]),
                            row[4] == null ? null : row[4].toString(),
                            toLongValue(row[6]),
                            toLocalDateTime(row[5]));
                })
                .toList();
        LOGGER.debug(
                "operation=REPORT_CUSTOMER_SEARCH limit={} rows={} result=SUCCESS durationMs={}",
                boundedLimit,
                results.size(),
                elapsedMillis(startTime));
        return results;
    }

    /** Report 5: Server-paginated customer history preserving Phase 1 visibility rules. */
    public Page<CustomerTransactionResponse> getCustomerTransactions(
            Long customerId,
            Pageable pageable,
            TransactionType transactionType,
            TransactionStatus status,
            String reference) {
        long startTime = System.nanoTime();
        if (customerId == null || customerId <= 0) {
            throw new InvalidTransactionException(
                    "Customer ID must be a positive number.");
        }
        if (!customerRepository.existsById(customerId)) {
            LOGGER.warn(
                    "operation=REPORT_CUSTOMER_HISTORY customerId={} result=REJECTED "
                            + "reason=customer_not_found",
                    customerId);
            throw new CustomerNotFoundException(
                    "Customer " + customerId + " was not found.");
        }
        String normalizedReference = normalizeSearch(reference, 50);

        Page<CustomerTransactionResponse> result = transactionRepository
                .findCustomerTransactions(
                        customerId,
                        transactionType,
                        status,
                        normalizedReference,
                        pageable)
                .map(CustomerTransactionResponse::from);
        LOGGER.info(
                "operation=REPORT_CUSTOMER_HISTORY customerId={} page={} size={} "
                        + "totalElements={} rows={} result=SUCCESS durationMs={}",
                customerId,
                result.getNumber(),
                result.getSize(),
                result.getTotalElements(),
                result.getNumberOfElements(),
                elapsedMillis(startTime));
        return result;
    }

    private long elapsedMillis(long startTime) {
        return (System.nanoTime() - startTime) / 1_000_000;
    }

    private String normalizeSearch(String value, int maxLength) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.trim().toLowerCase();
        if (trimmed.length() > maxLength) {
            throw new InvalidTransactionException(
                    "Search filter must not exceed " + maxLength
                            + " characters.");
        }
        return trimmed;
    }

    private Long parsePrefixedCustomerId(String normalizedQuery) {
        if (normalizedQuery == null) {
            return null;
        }
        String candidate = normalizedQuery.startsWith("cus-")
                ? normalizedQuery.substring(4)
                : normalizedQuery;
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

    private Long toLong(Object value) {
        return value == null ? null : ((Number) value).longValue();
    }

    private long toLongValue(Object value) {
        return value == null ? 0L : ((Number) value).longValue();
    }

    private String toStringValue(Object value) {
        return value == null ? null : value.toString();
    }

    private BigDecimal toBigDecimal(Object value) {
        if (value == null) {
            return BigDecimal.ZERO;
        }
        return value instanceof BigDecimal decimal
                ? decimal
                : new BigDecimal(value.toString());
    }

    private LocalDate toLocalDate(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof LocalDate localDate) {
            return localDate;
        }
        if (value instanceof Date sqlDate) {
            return sqlDate.toLocalDate();
        }
        return LocalDate.parse(value.toString());
    }

    private LocalDateTime toLocalDateTime(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof LocalDateTime localDateTime) {
            return localDateTime;
        }
        if (value instanceof Timestamp timestamp) {
            return timestamp.toLocalDateTime();
        }
        return LocalDateTime.parse(value.toString());
    }
}
