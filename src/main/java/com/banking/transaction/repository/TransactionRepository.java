
package com.banking.transaction.repository;

import com.banking.transaction.entity.Transaction;
import com.banking.transaction.entity.TransactionStatus;
import com.banking.transaction.entity.TransactionType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

public interface TransactionRepository
        extends JpaRepository<Transaction, Long> {

    boolean existsByTransactionReference(
            String transactionReference);

    @EntityGraph(attributePaths = {"fromAccount", "toAccount"})
    Optional<Transaction> findByIdempotencyKey(String idempotencyKey);

    long countByStatus(TransactionStatus status);

    @Query("SELECT t.status, COUNT(t) FROM Transaction t GROUP BY t.status")
    List<Object[]> countGroupedByStatus();

    @Query("""
            SELECT COALESCE(SUM(t.amount), 0)
            FROM Transaction t
            WHERE t.status = :status
            """)
    BigDecimal sumAmountByStatus(@Param("status") TransactionStatus status);

    @EntityGraph(attributePaths = {
            "fromAccount", "fromAccount.customer",
            "toAccount", "toAccount.customer"
    })
    @Query("SELECT t FROM Transaction t ORDER BY t.createdAt DESC, t.transactionId DESC")
    List<Transaction> findRecentWithDetails(Pageable pageable);

    @EntityGraph(attributePaths = {
            "fromAccount", "fromAccount.customer",
            "toAccount", "toAccount.customer"
    })
    List<Transaction> findWithAdminDetailsByTransactionIdIn(
            List<Long> transactionIds);

    /**
     * Fetches paginated admin transactions in two steps: first resolves page IDs
     * via native SQL without hydrating entities across unfiltered scans, then batch-hydrates
     * account and customer associations in a single {@code @EntityGraph} query.
     */
    default Page<Transaction> findAdminTransactions(
            TransactionType transactionType,
            TransactionStatus status,
            String searchTerm,
            Long transactionIdSearch,
            Pageable pageable) {
        String typeValue = transactionType == null ? null : transactionType.name();
        String statusValue = status == null ? null : status.name();
        String normalizedSearch = searchTerm == null || searchTerm.isBlank()
                ? null
                : searchTerm.trim().toLowerCase();

        long total = normalizedSearch == null && transactionIdSearch == null
                ? countAdminTransactionsUnfilteredSearch(typeValue, statusValue)
                : countAdminTransactionsWithSearch(
                        typeValue, statusValue, normalizedSearch,
                        transactionIdSearch);
        if (total == 0) {
            return Page.empty(pageable);
        }

        Sort.Order createdAtOrder = pageable.getSort().getOrderFor("createdAt");
        boolean ascending = createdAtOrder != null
                && createdAtOrder.getDirection() == Sort.Direction.ASC;

        List<Long> transactionIds;
        if (normalizedSearch == null && transactionIdSearch == null) {
            transactionIds = ascending
                    ? findAdminTransactionIdsAsc(
                            typeValue, statusValue,
                            pageable.getPageSize(), pageable.getOffset())
                    : findAdminTransactionIdsDesc(
                            typeValue, statusValue,
                            pageable.getPageSize(), pageable.getOffset());
        } else {
            transactionIds = ascending
                    ? searchAdminTransactionIdsAsc(
                            typeValue, statusValue, normalizedSearch,
                            transactionIdSearch,
                            pageable.getPageSize(), pageable.getOffset())
                    : searchAdminTransactionIdsDesc(
                            typeValue, statusValue, normalizedSearch,
                            transactionIdSearch,
                            pageable.getPageSize(), pageable.getOffset());
        }

        if (transactionIds.isEmpty()) {
            return new PageImpl<>(List.of(), pageable, total);
        }

        Map<Long, Transaction> byId =
                findWithAdminDetailsByTransactionIdIn(transactionIds)
                        .stream()
                        .collect(Collectors.toMap(
                                Transaction::getTransactionId,
                                Function.identity()));

        List<Transaction> ordered = transactionIds.stream()
                .map(byId::get)
                .filter(java.util.Objects::nonNull)
                .toList();

        return new PageImpl<>(ordered, pageable, total);
    }

    @Query(
            value = """
                    SELECT COUNT(*)
                    FROM transactions t
                    WHERE (:transactionType IS NULL OR t.transaction_type = :transactionType)
                      AND (:status IS NULL OR t.status = :status)
                    """,
            nativeQuery = true)
    long countAdminTransactionsUnfilteredSearch(
            @Param("transactionType") String transactionType,
            @Param("status") String status);

    @Query(
            value = """
                    SELECT t.transaction_id
                    FROM transactions t
                    WHERE (:transactionType IS NULL OR t.transaction_type = :transactionType)
                      AND (:status IS NULL OR t.status = :status)
                    ORDER BY t.created_at DESC, t.transaction_id DESC
                    LIMIT :pageSize OFFSET :offset
                    """,
            nativeQuery = true)
    List<Long> findAdminTransactionIdsDesc(
            @Param("transactionType") String transactionType,
            @Param("status") String status,
            @Param("pageSize") int pageSize,
            @Param("offset") long offset);

    @Query(
            value = """
                    SELECT t.transaction_id
                    FROM transactions t
                    WHERE (:transactionType IS NULL OR t.transaction_type = :transactionType)
                      AND (:status IS NULL OR t.status = :status)
                    ORDER BY t.created_at ASC, t.transaction_id ASC
                    LIMIT :pageSize OFFSET :offset
                    """,
            nativeQuery = true)
    List<Long> findAdminTransactionIdsAsc(
            @Param("transactionType") String transactionType,
            @Param("status") String status,
            @Param("pageSize") int pageSize,
            @Param("offset") long offset);

    @Query(
            value = """
                    SELECT COUNT(*)
                    FROM transactions t
                    LEFT JOIN accounts a1 ON a1.account_id = t.from_account_id
                    LEFT JOIN customers c1 ON c1.customer_id = a1.customer_id
                    LEFT JOIN accounts a2 ON a2.account_id = t.to_account_id
                    LEFT JOIN customers c2 ON c2.customer_id = a2.customer_id
                    WHERE (:transactionType IS NULL OR t.transaction_type = :transactionType)
                      AND (:status IS NULL OR t.status = :status)
                      AND (
                        (:transactionIdSearch IS NOT NULL AND t.transaction_id = :transactionIdSearch)
                        OR LOWER(t.transaction_reference) LIKE CONCAT('%', :searchTerm, '%')
                        OR (a1.account_number IS NOT NULL
                            AND LOWER(a1.account_number) LIKE CONCAT('%', :searchTerm, '%'))
                        OR (a2.account_number IS NOT NULL
                            AND LOWER(a2.account_number) LIKE CONCAT('%', :searchTerm, '%'))
                        OR (c1.customer_id IS NOT NULL
                            AND LOWER(CONCAT(c1.first_name, ' ', c1.last_name))
                                LIKE CONCAT('%', :searchTerm, '%'))
                        OR (c2.customer_id IS NOT NULL
                            AND LOWER(CONCAT(c2.first_name, ' ', c2.last_name))
                                LIKE CONCAT('%', :searchTerm, '%'))
                      )
                    """,
            nativeQuery = true)
    long countAdminTransactionsWithSearch(
            @Param("transactionType") String transactionType,
            @Param("status") String status,
            @Param("searchTerm") String searchTerm,
            @Param("transactionIdSearch") Long transactionIdSearch);

    @Query(
            value = """
                    SELECT t.transaction_id
                    FROM transactions t
                    LEFT JOIN accounts a1 ON a1.account_id = t.from_account_id
                    LEFT JOIN customers c1 ON c1.customer_id = a1.customer_id
                    LEFT JOIN accounts a2 ON a2.account_id = t.to_account_id
                    LEFT JOIN customers c2 ON c2.customer_id = a2.customer_id
                    WHERE (:transactionType IS NULL OR t.transaction_type = :transactionType)
                      AND (:status IS NULL OR t.status = :status)
                      AND (
                        (:transactionIdSearch IS NOT NULL AND t.transaction_id = :transactionIdSearch)
                        OR LOWER(t.transaction_reference) LIKE CONCAT('%', :searchTerm, '%')
                        OR (a1.account_number IS NOT NULL
                            AND LOWER(a1.account_number) LIKE CONCAT('%', :searchTerm, '%'))
                        OR (a2.account_number IS NOT NULL
                            AND LOWER(a2.account_number) LIKE CONCAT('%', :searchTerm, '%'))
                        OR (c1.customer_id IS NOT NULL
                            AND LOWER(CONCAT(c1.first_name, ' ', c1.last_name))
                                LIKE CONCAT('%', :searchTerm, '%'))
                        OR (c2.customer_id IS NOT NULL
                            AND LOWER(CONCAT(c2.first_name, ' ', c2.last_name))
                                LIKE CONCAT('%', :searchTerm, '%'))
                      )
                    ORDER BY t.created_at DESC, t.transaction_id DESC
                    LIMIT :pageSize OFFSET :offset
                    """,
            nativeQuery = true)
    List<Long> searchAdminTransactionIdsDesc(
            @Param("transactionType") String transactionType,
            @Param("status") String status,
            @Param("searchTerm") String searchTerm,
            @Param("transactionIdSearch") Long transactionIdSearch,
            @Param("pageSize") int pageSize,
            @Param("offset") long offset);

    @Query(
            value = """
                    SELECT t.transaction_id
                    FROM transactions t
                    LEFT JOIN accounts a1 ON a1.account_id = t.from_account_id
                    LEFT JOIN customers c1 ON c1.customer_id = a1.customer_id
                    LEFT JOIN accounts a2 ON a2.account_id = t.to_account_id
                    LEFT JOIN customers c2 ON c2.customer_id = a2.customer_id
                    WHERE (:transactionType IS NULL OR t.transaction_type = :transactionType)
                      AND (:status IS NULL OR t.status = :status)
                      AND (
                        (:transactionIdSearch IS NOT NULL AND t.transaction_id = :transactionIdSearch)
                        OR LOWER(t.transaction_reference) LIKE CONCAT('%', :searchTerm, '%')
                        OR (a1.account_number IS NOT NULL
                            AND LOWER(a1.account_number) LIKE CONCAT('%', :searchTerm, '%'))
                        OR (a2.account_number IS NOT NULL
                            AND LOWER(a2.account_number) LIKE CONCAT('%', :searchTerm, '%'))
                        OR (c1.customer_id IS NOT NULL
                            AND LOWER(CONCAT(c1.first_name, ' ', c1.last_name))
                                LIKE CONCAT('%', :searchTerm, '%'))
                        OR (c2.customer_id IS NOT NULL
                            AND LOWER(CONCAT(c2.first_name, ' ', c2.last_name))
                                LIKE CONCAT('%', :searchTerm, '%'))
                      )
                    ORDER BY t.created_at ASC, t.transaction_id ASC
                    LIMIT :pageSize OFFSET :offset
                    """,
            nativeQuery = true)
    List<Long> searchAdminTransactionIdsAsc(
            @Param("transactionType") String transactionType,
            @Param("status") String status,
            @Param("searchTerm") String searchTerm,
            @Param("transactionIdSearch") Long transactionIdSearch,
            @Param("pageSize") int pageSize,
            @Param("offset") long offset);

    default Page<Transaction> findByCustomerId(
            Long customerId,
            Pageable pageable) {
        return findCustomerTransactions(
                customerId, null, null, null, pageable);
    }

    /**
     * Fetches paginated customer history using disjoint indexed sender and receiver
     * {@code UNION ALL} branches capped at {@code branchLimit = offset + size}:
     * - Branch 1: transactions initiated from any owned account (includes REJECTED/FAILED).
     * - Branch 2: incoming non-rejected/non-failed transfers and deposits/withdrawals,
     *   excluding same-customer source accounts so self-transfers appear once.
     */
    default Page<Transaction> findCustomerTransactions(
            Long customerId,
            TransactionType transactionType,
            TransactionStatus status,
            String reference,
            Pageable pageable) {
        String typeValue = transactionType == null
                ? null
                : transactionType.name();
        String statusValue = status == null
                ? null
                : status.name();
        String normalizedReference = reference == null || reference.isBlank()
                ? null
                : reference.trim().toLowerCase();

        long total = countCustomerTransactions(
                customerId, typeValue, statusValue, normalizedReference);
        if (total == 0) {
            return Page.empty(pageable);
        }

        Sort.Order createdAtOrder = pageable.getSort().getOrderFor("createdAt");
        boolean ascending = createdAtOrder != null
                && createdAtOrder.getDirection() == Sort.Direction.ASC;
        long branchLimit = Math.min(
                pageable.getOffset() + pageable.getPageSize(),
                Integer.MAX_VALUE);

        List<Long> transactionIds = ascending
                ? findCustomerTransactionIdsAsc(
                        customerId,
                        typeValue,
                        statusValue,
                        normalizedReference,
                        branchLimit,
                        pageable.getPageSize(),
                        pageable.getOffset())
                : findCustomerTransactionIdsDesc(
                        customerId,
                        typeValue,
                        statusValue,
                        normalizedReference,
                        branchLimit,
                        pageable.getPageSize(),
                        pageable.getOffset());

        if (transactionIds.isEmpty()) {
            return new PageImpl<>(List.of(), pageable, total);
        }

        Map<Long, Transaction> byId = findWithAccountsByTransactionIdIn(transactionIds)
                .stream()
                .collect(Collectors.toMap(
                        Transaction::getTransactionId,
                        Function.identity()));

        List<Transaction> ordered = transactionIds.stream()
                .map(byId::get)
                .filter(java.util.Objects::nonNull)
                .toList();

        return new PageImpl<>(ordered, pageable, total);
    }

    @EntityGraph(attributePaths = {"fromAccount", "toAccount"})
    List<Transaction> findWithAccountsByTransactionIdIn(
            List<Long> transactionIds);

    @Query(
            value = """
                    SELECT matched.transaction_id
                    FROM (
                        (
                            SELECT t1.transaction_id, t1.created_at
                            FROM transactions t1
                            JOIN accounts a1
                              ON a1.account_id = t1.from_account_id
                            WHERE a1.customer_id = :customerId
                              AND (:transactionType IS NULL
                                   OR t1.transaction_type = :transactionType)
                              AND (:status IS NULL OR t1.status = :status)
                              AND (:reference IS NULL
                                   OR LOWER(t1.transaction_reference)
                                      LIKE CONCAT('%', :reference, '%'))
                            ORDER BY t1.created_at DESC, t1.transaction_id DESC
                            LIMIT :branchLimit
                        )
                        UNION ALL
                        (
                            SELECT t2.transaction_id, t2.created_at
                            FROM transactions t2
                            JOIN accounts a2
                              ON a2.account_id = t2.to_account_id
                            LEFT JOIN accounts a_from
                              ON a_from.account_id = t2.from_account_id
                            WHERE a2.customer_id = :customerId
                              AND (t2.transaction_type <> 'TRANSFER'
                                   OR t2.status NOT IN ('REJECTED', 'FAILED'))
                              AND (a_from.account_id IS NULL
                                   OR a_from.customer_id <> :customerId)
                              AND (:transactionType IS NULL
                                   OR t2.transaction_type = :transactionType)
                              AND (:status IS NULL OR t2.status = :status)
                              AND (:reference IS NULL
                                   OR LOWER(t2.transaction_reference)
                                      LIKE CONCAT('%', :reference, '%'))
                            ORDER BY t2.created_at DESC, t2.transaction_id DESC
                            LIMIT :branchLimit
                        )
                    ) AS matched
                    ORDER BY matched.created_at DESC, matched.transaction_id DESC
                    LIMIT :pageSize OFFSET :offset
                    """,
            nativeQuery = true)
    List<Long> findCustomerTransactionIdsDesc(
            @Param("customerId") Long customerId,
            @Param("transactionType") String transactionType,
            @Param("status") String status,
            @Param("reference") String reference,
            @Param("branchLimit") long branchLimit,
            @Param("pageSize") int pageSize,
            @Param("offset") long offset);

    @Query(
            value = """
                    SELECT matched.transaction_id
                    FROM (
                        (
                            SELECT t1.transaction_id, t1.created_at
                            FROM transactions t1
                            JOIN accounts a1
                              ON a1.account_id = t1.from_account_id
                            WHERE a1.customer_id = :customerId
                              AND (:transactionType IS NULL
                                   OR t1.transaction_type = :transactionType)
                              AND (:status IS NULL OR t1.status = :status)
                              AND (:reference IS NULL
                                   OR LOWER(t1.transaction_reference)
                                      LIKE CONCAT('%', :reference, '%'))
                            ORDER BY t1.created_at ASC, t1.transaction_id ASC
                            LIMIT :branchLimit
                        )
                        UNION ALL
                        (
                            SELECT t2.transaction_id, t2.created_at
                            FROM transactions t2
                            JOIN accounts a2
                              ON a2.account_id = t2.to_account_id
                            LEFT JOIN accounts a_from
                              ON a_from.account_id = t2.from_account_id
                            WHERE a2.customer_id = :customerId
                              AND (t2.transaction_type <> 'TRANSFER'
                                   OR t2.status NOT IN ('REJECTED', 'FAILED'))
                              AND (a_from.account_id IS NULL
                                   OR a_from.customer_id <> :customerId)
                              AND (:transactionType IS NULL
                                   OR t2.transaction_type = :transactionType)
                              AND (:status IS NULL OR t2.status = :status)
                              AND (:reference IS NULL
                                   OR LOWER(t2.transaction_reference)
                                      LIKE CONCAT('%', :reference, '%'))
                            ORDER BY t2.created_at ASC, t2.transaction_id ASC
                            LIMIT :branchLimit
                        )
                    ) AS matched
                    ORDER BY matched.created_at ASC, matched.transaction_id ASC
                    LIMIT :pageSize OFFSET :offset
                    """,
            nativeQuery = true)
    List<Long> findCustomerTransactionIdsAsc(
            @Param("customerId") Long customerId,
            @Param("transactionType") String transactionType,
            @Param("status") String status,
            @Param("reference") String reference,
            @Param("branchLimit") long branchLimit,
            @Param("pageSize") int pageSize,
            @Param("offset") long offset);

    @Query(
            value = """
                    SELECT COUNT(*)
                    FROM (
                        SELECT t1.transaction_id
                        FROM transactions t1
                        JOIN accounts a1
                          ON a1.account_id = t1.from_account_id
                        WHERE a1.customer_id = :customerId
                          AND (:transactionType IS NULL
                               OR t1.transaction_type = :transactionType)
                          AND (:status IS NULL OR t1.status = :status)
                          AND (:reference IS NULL
                               OR LOWER(t1.transaction_reference)
                                  LIKE CONCAT('%', :reference, '%'))
                        UNION ALL
                        SELECT t2.transaction_id
                        FROM transactions t2
                        JOIN accounts a2
                          ON a2.account_id = t2.to_account_id
                        LEFT JOIN accounts a_from
                          ON a_from.account_id = t2.from_account_id
                        WHERE a2.customer_id = :customerId
                          AND (t2.transaction_type <> 'TRANSFER'
                               OR t2.status NOT IN ('REJECTED', 'FAILED'))
                          AND (a_from.account_id IS NULL
                               OR a_from.customer_id <> :customerId)
                          AND (:transactionType IS NULL
                               OR t2.transaction_type = :transactionType)
                          AND (:status IS NULL OR t2.status = :status)
                          AND (:reference IS NULL
                               OR LOWER(t2.transaction_reference)
                                  LIKE CONCAT('%', :reference, '%'))
                    ) AS matched
                    """,
            nativeQuery = true)
    long countCustomerTransactions(
            @Param("customerId") Long customerId,
            @Param("transactionType") String transactionType,
            @Param("status") String status,
            @Param("reference") String reference);

    // Report 1: Rank accounts by settled SUCCESS participation count without
    // double-counting self-transfers; pre-aggregates each endpoint before UNION ALL.
    @Query(
            value = """
                    SELECT agg.account_id,
                           a.account_number,
                           a.account_type,
                           a.status,
                           c.customer_id,
                           CONCAT(c.first_name, ' ', c.last_name) AS customer_name,
                           agg.total_transactions,
                           agg.total_amount
                    FROM (
                        SELECT per_role.account_id,
                               SUM(per_role.tx_count) AS total_transactions,
                               COALESCE(SUM(per_role.tx_amount), 0) AS total_amount
                        FROM (
                            SELECT t1.from_account_id AS account_id,
                                   COUNT(*) AS tx_count,
                                   COALESCE(SUM(t1.amount), 0) AS tx_amount
                            FROM transactions t1
                            WHERE t1.from_account_id IS NOT NULL
                              AND t1.status = 'SUCCESS'
                            GROUP BY t1.from_account_id
                            UNION ALL
                            SELECT t2.to_account_id AS account_id,
                                   COUNT(*) AS tx_count,
                                   COALESCE(SUM(t2.amount), 0) AS tx_amount
                            FROM transactions t2
                            WHERE t2.to_account_id IS NOT NULL
                              AND t2.status = 'SUCCESS'
                              AND (t2.from_account_id IS NULL
                                   OR t2.to_account_id <> t2.from_account_id)
                            GROUP BY t2.to_account_id
                        ) per_role
                        GROUP BY per_role.account_id
                        ORDER BY total_transactions DESC,
                                 total_amount DESC,
                                 per_role.account_id ASC
                        LIMIT :maxRows
                    ) agg
                    JOIN accounts a ON a.account_id = agg.account_id
                    JOIN customers c ON c.customer_id = a.customer_id
                    ORDER BY agg.total_transactions DESC,
                             agg.total_amount DESC,
                             a.account_id ASC
                    """,
            nativeQuery = true)
    List<Object[]> findTopAccountsByTransactionVolume(
            @Param("maxRows") int maxRows);

    // Report 2: Count grouped failure/rejection buckets and fetch a single page
    // without multiplying rows by joining audit logs.
    @Query(
            value = """
                    SELECT COUNT(*)
                    FROM (
                        SELECT 1
                        FROM transactions t
                        LEFT JOIN failed_transactions ft
                          ON ft.transaction_id = t.transaction_id
                        WHERE t.status IN ('FAILED', 'REJECTED')
                        GROUP BY t.status,
                                 COALESCE(
                                     NULLIF(TRIM(ft.error_category), ''),
                                     CASE WHEN t.status = 'REJECTED'
                                          THEN 'BUSINESS_REJECTION'
                                          ELSE 'UNSPECIFIED' END
                                 ),
                                 COALESCE(
                                     NULLIF(TRIM(t.failure_reason), ''),
                                     NULLIF(TRIM(ft.reason), ''),
                                     'Unspecified reason'
                                 )
                    ) grouped_failures
                    """,
            nativeQuery = true)
    long countFailedTransactionsGroupedByReason();

    @Query(
            value = """
                    SELECT t.status AS tx_status,
                           COALESCE(
                               NULLIF(TRIM(ft.error_category), ''),
                               CASE WHEN t.status = 'REJECTED'
                                    THEN 'BUSINESS_REJECTION'
                                    ELSE 'UNSPECIFIED' END
                           ) AS resolved_category,
                           COALESCE(
                               NULLIF(TRIM(t.failure_reason), ''),
                               NULLIF(TRIM(ft.reason), ''),
                               'Unspecified reason'
                           ) AS resolved_reason,
                           COUNT(*) AS total_transactions,
                           COALESCE(SUM(t.amount), 0) AS total_amount
                    FROM transactions t
                    LEFT JOIN failed_transactions ft
                      ON ft.transaction_id = t.transaction_id
                    WHERE t.status IN ('FAILED', 'REJECTED')
                    GROUP BY t.status, resolved_category, resolved_reason
                    ORDER BY total_transactions DESC,
                             total_amount DESC,
                             resolved_reason ASC,
                             t.status ASC,
                             resolved_category ASC
                    LIMIT :pageSize OFFSET :offset
                    """,
            nativeQuery = true)
    List<Object[]> findFailedTransactionsGroupedByReasonPaged(
            @Param("pageSize") int pageSize,
            @Param("offset") long offset);

    // Report 3: Count grouped (date, transaction_type) buckets and fetch a single page
    // using an inclusive-start / exclusive-end timestamp window.
    @Query(
            value = """
                    SELECT COUNT(*)
                    FROM (
                        SELECT 1
                        FROM transactions t
                        WHERE t.status = 'SUCCESS'
                          AND t.created_at >= :startTimestamp
                          AND t.created_at < :endExclusiveTimestamp
                          AND (:transactionType IS NULL
                               OR t.transaction_type = :transactionType)
                        GROUP BY DATE(t.created_at), t.transaction_type
                    ) grouped_daily
                    """,
            nativeQuery = true)
    long countDailyTransactionSummary(
            @Param("startTimestamp") LocalDateTime startTimestamp,
            @Param("endExclusiveTimestamp") LocalDateTime endExclusiveTimestamp,
            @Param("transactionType") String transactionType);

    @Query(
            value = """
                    SELECT DATE(t.created_at) AS transaction_date,
                           t.transaction_type,
                           COUNT(*) AS total_transactions,
                           COALESCE(SUM(t.amount), 0) AS total_amount
                    FROM transactions t
                    WHERE t.status = 'SUCCESS'
                      AND t.created_at >= :startTimestamp
                      AND t.created_at < :endExclusiveTimestamp
                      AND (:transactionType IS NULL
                           OR t.transaction_type = :transactionType)
                    GROUP BY DATE(t.created_at), t.transaction_type
                    ORDER BY transaction_date DESC, t.transaction_type ASC
                    LIMIT :pageSize OFFSET :offset
                    """,
            nativeQuery = true)
    List<Object[]> findDailyTransactionSummaryPaged(
            @Param("startTimestamp") LocalDateTime startTimestamp,
            @Param("endExclusiveTimestamp") LocalDateTime endExclusiveTimestamp,
            @Param("transactionType") String transactionType,
            @Param("pageSize") int pageSize,
            @Param("offset") long offset);

    // Report 4: Count qualifying accounts strictly exceeding N unique participating
    // transactions and fetch only the requested page before joining accounts/customers.
    @Query(
            value = """
                    SELECT COUNT(*)
                    FROM (
                        SELECT per_role.account_id
                        FROM (
                            SELECT t1.from_account_id AS account_id,
                                   COUNT(*) AS tx_count
                            FROM transactions t1
                            WHERE t1.from_account_id IS NOT NULL
                            GROUP BY t1.from_account_id
                            UNION ALL
                            SELECT t2.to_account_id AS account_id,
                                   COUNT(*) AS tx_count
                            FROM transactions t2
                            WHERE t2.to_account_id IS NOT NULL
                              AND (t2.from_account_id IS NULL
                                   OR t2.to_account_id <> t2.from_account_id)
                            GROUP BY t2.to_account_id
                        ) per_role
                        GROUP BY per_role.account_id
                        HAVING SUM(per_role.tx_count) > :minTransactions
                    ) qualifying_accounts
                    """,
            nativeQuery = true)
    long countAccountsAboveTransactionThreshold(
            @Param("minTransactions") long minTransactions);

    @Query(
            value = """
                    SELECT a.account_id,
                           a.account_number,
                           a.account_type,
                           a.status,
                           c.customer_id,
                           CONCAT(c.first_name, ' ', c.last_name) AS customer_name,
                           agg.total_transactions,
                           agg.total_amount
                    FROM (
                        SELECT per_role.account_id,
                               SUM(per_role.tx_count) AS total_transactions,
                               COALESCE(SUM(per_role.tx_amount), 0) AS total_amount
                        FROM (
                            SELECT t1.from_account_id AS account_id,
                                   COUNT(*) AS tx_count,
                                   COALESCE(SUM(t1.amount), 0) AS tx_amount
                            FROM transactions t1
                            WHERE t1.from_account_id IS NOT NULL
                            GROUP BY t1.from_account_id
                            UNION ALL
                            SELECT t2.to_account_id AS account_id,
                                   COUNT(*) AS tx_count,
                                   COALESCE(SUM(t2.amount), 0) AS tx_amount
                            FROM transactions t2
                            WHERE t2.to_account_id IS NOT NULL
                              AND (t2.from_account_id IS NULL
                                   OR t2.to_account_id <> t2.from_account_id)
                            GROUP BY t2.to_account_id
                        ) per_role
                        GROUP BY per_role.account_id
                        HAVING SUM(per_role.tx_count) > :minTransactions
                        ORDER BY total_transactions DESC,
                                 total_amount DESC,
                                 per_role.account_id ASC
                        LIMIT :pageSize OFFSET :offset
                    ) agg
                    JOIN accounts a ON a.account_id = agg.account_id
                    JOIN customers c ON c.customer_id = a.customer_id
                    ORDER BY agg.total_transactions DESC,
                             agg.total_amount DESC,
                             a.account_id ASC
                    """,
            nativeQuery = true)
    List<Object[]> findAccountsAboveTransactionThresholdPaged(
            @Param("minTransactions") long minTransactions,
            @Param("pageSize") int pageSize,
            @Param("offset") long offset);
}
