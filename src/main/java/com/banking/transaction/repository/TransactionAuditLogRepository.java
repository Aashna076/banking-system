
package com.banking.transaction.repository;

import com.banking.transaction.entity.TransactionAuditLog;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TransactionAuditLogRepository
        extends JpaRepository<TransactionAuditLog, Long> {
}

