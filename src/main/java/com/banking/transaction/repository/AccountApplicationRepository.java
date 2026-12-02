
package com.banking.transaction.repository;

import com.banking.transaction.entity.AccountApplication;
import com.banking.transaction.entity.AccountApplicationStatus;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface AccountApplicationRepository
        extends JpaRepository<AccountApplication, Long> {

    List<AccountApplication> findByStatus(
            AccountApplicationStatus status);

    List<AccountApplication> findByCustomerCustomerId(
            Long customerId);

    List<AccountApplication> findByCustomerCustomerIdAndStatus(
            Long customerId,
            AccountApplicationStatus status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT a
            FROM AccountApplication a
            WHERE a.applicationId = :applicationId
            """)
    Optional<AccountApplication> findByIdForUpdate(
            @Param("applicationId") Long applicationId);
}
