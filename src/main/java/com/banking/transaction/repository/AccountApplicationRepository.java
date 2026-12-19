
package com.banking.transaction.repository;

import com.banking.transaction.entity.AccountApplication;
import com.banking.transaction.entity.AccountApplicationStatus;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface AccountApplicationRepository
        extends JpaRepository<AccountApplication, Long> {

    @EntityGraph(attributePaths = {"customer", "account"})
    List<AccountApplication> findByStatus(
            AccountApplicationStatus status);

    @EntityGraph(attributePaths = {"customer", "account"})
    List<AccountApplication> findByCustomerCustomerId(
            Long customerId);

    @EntityGraph(attributePaths = {"customer", "account"})
    List<AccountApplication> findByCustomerCustomerIdAndStatus(
            Long customerId,
            AccountApplicationStatus status);

    boolean existsByApplicationReference(String applicationReference);

    long countByStatus(AccountApplicationStatus status);

    @Query("""
            SELECT a.status, COUNT(a)
            FROM AccountApplication a
            GROUP BY a.status
            """)
    List<Object[]> countGroupedByStatus();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT a
            FROM AccountApplication a
            WHERE a.applicationId = :applicationId
            """)
    Optional<AccountApplication> findByIdForUpdate(
            @Param("applicationId") Long applicationId);
}
