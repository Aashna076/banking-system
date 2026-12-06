
package com.banking.transaction.repository;

import com.banking.transaction.entity.FailedTransaction;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FailedTransactionRepository
        extends JpaRepository<FailedTransaction, Long> {
}

