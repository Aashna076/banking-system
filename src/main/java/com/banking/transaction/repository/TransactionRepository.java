
package com.banking.transaction.repository;

import com.banking.transaction.entity.Transaction;
import com.banking.transaction.entity.TransactionStatus;
import com.banking.transaction.entity.TransactionType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.EntityGraph;
import java.util.List;
import java.util.Optional;

public interface TransactionRepository
        extends JpaRepository<Transaction, Long> {

    boolean existsByTransactionReference(
            String transactionReference);

    @EntityGraph(attributePaths = {"fromAccount", "toAccount"})
    Optional<Transaction> findByIdempotencyKey(String idempotencyKey);

    long countByStatus(TransactionStatus status);

    List<Transaction> findAllByOrderByCreatedAtDesc();

    @Query(
            value = """
                    SELECT DISTINCT t FROM Transaction t
                    LEFT JOIN t.fromAccount source
                    LEFT JOIN source.customer sourceCustomer
                    LEFT JOIN t.toAccount destination
                    LEFT JOIN destination.customer destinationCustomer
                    WHERE sourceCustomer.customerId = :customerId
                       OR destinationCustomer.customerId = :customerId
                    """,
            countQuery = """
                    SELECT COUNT(DISTINCT t) FROM Transaction t
                    LEFT JOIN t.fromAccount source
                    LEFT JOIN source.customer sourceCustomer
                    LEFT JOIN t.toAccount destination
                    LEFT JOIN destination.customer destinationCustomer
                    WHERE sourceCustomer.customerId = :customerId
                       OR destinationCustomer.customerId = :customerId
                    """)
    Page<Transaction> findByCustomerId(
            @Param("customerId") Long customerId,
            Pageable pageable);

    @Query(
            value = """
                    SELECT DISTINCT t FROM Transaction t
                    LEFT JOIN t.fromAccount source
                    LEFT JOIN source.customer sourceCustomer
                    LEFT JOIN t.toAccount destination
                    LEFT JOIN destination.customer destinationCustomer
                    WHERE (sourceCustomer.customerId = :customerId
                       OR destinationCustomer.customerId = :customerId)
                      AND (:transactionType IS NULL
                           OR t.transactionType = :transactionType)
                      AND (:status IS NULL OR t.status = :status)
                      AND (:reference IS NULL
                           OR LOWER(t.transactionReference)
                              LIKE CONCAT('%', :reference, '%'))
                    """,
            countQuery = """
                    SELECT COUNT(DISTINCT t) FROM Transaction t
                    LEFT JOIN t.fromAccount source
                    LEFT JOIN source.customer sourceCustomer
                    LEFT JOIN t.toAccount destination
                    LEFT JOIN destination.customer destinationCustomer
                    WHERE (sourceCustomer.customerId = :customerId
                       OR destinationCustomer.customerId = :customerId)
                      AND (:transactionType IS NULL
                           OR t.transactionType = :transactionType)
                      AND (:status IS NULL OR t.status = :status)
                      AND (:reference IS NULL
                           OR LOWER(t.transactionReference)
                              LIKE CONCAT('%', :reference, '%'))
                    """)
    Page<Transaction> findCustomerTransactions(
            @Param("customerId") Long customerId,
            @Param("transactionType") TransactionType transactionType,
            @Param("status") TransactionStatus status,
            @Param("reference") String reference,
            Pageable pageable);
}
