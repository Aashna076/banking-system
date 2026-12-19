
package com.banking.transaction.repository;

import com.banking.transaction.entity.Account;
import com.banking.transaction.entity.AccountStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface AccountRepository
        extends JpaRepository<Account, Long> {

    Optional<Account> findByAccountNumber(String accountNumber);

    List<Account> findByCustomerCustomerId(Long customerId);

    boolean existsByAccountNumber(String accountNumber);

    @EntityGraph(attributePaths = {"customer"})
    @Query("SELECT a FROM Account a")
    List<Account> findRecentWithCustomer(Pageable pageable);

    @EntityGraph(attributePaths = {"customer"})
    @Query(
            value = """
                    SELECT a
                    FROM Account a
                    JOIN a.customer c
                    WHERE (:status IS NULL OR a.status = :status)
                      AND (
                        :searchTerm IS NULL
                        OR LOWER(a.accountNumber) LIKE CONCAT('%', :searchTerm, '%')
                        OR LOWER(CONCAT(c.firstName, ' ', c.lastName))
                           LIKE CONCAT('%', :searchTerm, '%')
                        OR (:accountIdSearch IS NOT NULL AND a.accountId = :accountIdSearch)
                      )
                    """,
            countQuery = """
                    SELECT COUNT(a)
                    FROM Account a
                    JOIN a.customer c
                    WHERE (:status IS NULL OR a.status = :status)
                      AND (
                        :searchTerm IS NULL
                        OR LOWER(a.accountNumber) LIKE CONCAT('%', :searchTerm, '%')
                        OR LOWER(CONCAT(c.firstName, ' ', c.lastName))
                           LIKE CONCAT('%', :searchTerm, '%')
                        OR (:accountIdSearch IS NOT NULL AND a.accountId = :accountIdSearch)
                      )
                    """)
    Page<Account> findAdminAccounts(
            @Param("status") AccountStatus status,
            @Param("searchTerm") String searchTerm,
            @Param("accountIdSearch") Long accountIdSearch,
            Pageable pageable);

    @Query("""
            SELECT a.status, COUNT(a), COALESCE(SUM(a.balance), 0)
            FROM Account a
            GROUP BY a.status
            """)
    List<Object[]> summarizeByStatus();

    @Query("""
            SELECT a.customer.customerId, COUNT(a)
            FROM Account a
            GROUP BY a.customer.customerId
            """)
    List<Object[]> countGroupedByCustomerId();

    // Locks an account row until the database transaction completes
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM Account a WHERE a.accountId = :accountId")
    Optional<Account> findByIdForUpdate(
            @Param("accountId") Long accountId);
}


