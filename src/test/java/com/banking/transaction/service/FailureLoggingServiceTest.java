package com.banking.transaction.service;

import com.banking.transaction.entity.Account;
import com.banking.transaction.entity.AuditResult;
import com.banking.transaction.entity.FailedTransaction;
import com.banking.transaction.entity.Transaction;
import com.banking.transaction.entity.TransactionAuditLog;
import com.banking.transaction.entity.TransactionStatus;
import com.banking.transaction.entity.TransactionType;
import com.banking.transaction.repository.AccountRepository;
import com.banking.transaction.repository.FailedTransactionRepository;
import com.banking.transaction.repository.TransactionAuditLogRepository;
import com.banking.transaction.repository.TransactionRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class FailureLoggingServiceTest {

    @Mock
    private FailedTransactionRepository failedTransactionRepository;

    @Mock
    private TransactionRepository transactionRepository;

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private TransactionAuditLogRepository auditLogRepository;

    @InjectMocks
    private FailureLoggingService failureLoggingService;

    @Test
    void rejectionPersistsRejectedTransactionAndAuditWithoutFailureRow() {
        Account account = new Account();
        account.setAccountId(17L);
        when(accountRepository.findById(17L)).thenReturn(Optional.of(account));
        when(transactionRepository.save(any(Transaction.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        BigDecimal amount = new BigDecimal("7000.00");

        failureLoggingService.logRejected(
                "TXN-REJECTED",
                "IDEM-REJECTED",
                17L,
                null,
                TransactionType.WITHDRAWAL,
                amount,
                "Insufficient balance",
                17L);

        ArgumentCaptor<Transaction> transactionCaptor =
                ArgumentCaptor.forClass(Transaction.class);
        verify(transactionRepository).save(transactionCaptor.capture());
        Transaction savedTransaction = transactionCaptor.getValue();
        assertEquals(TransactionStatus.REJECTED, savedTransaction.getStatus());
        assertEquals("IDEM-REJECTED", savedTransaction.getIdempotencyKey());
        assertEquals("Insufficient balance", savedTransaction.getFailureReason());
        assertSame(account, savedTransaction.getFromAccount());

        ArgumentCaptor<TransactionAuditLog> auditCaptor =
                ArgumentCaptor.forClass(TransactionAuditLog.class);
        verify(auditLogRepository).save(auditCaptor.capture());
        assertEquals(AuditResult.REJECTED, auditCaptor.getValue().getResult());
        assertSame(savedTransaction, auditCaptor.getValue().getTransaction());
        assertEquals(17L, auditCaptor.getValue().getDurationMs());
        verify(failedTransactionRepository, never())
                .save(any(FailedTransaction.class));
    }

    @Test
    void failurePersistsFailedRowAndFailedAudit() {
        Account account = new Account();
        account.setAccountId(18L);
        when(accountRepository.findById(18L)).thenReturn(Optional.of(account));
        when(transactionRepository.save(any(Transaction.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(failedTransactionRepository.save(any(FailedTransaction.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        failureLoggingService.logFailure(
                "TXN-FAILED",
                18L,
                null,
                TransactionType.WITHDRAWAL,
                new BigDecimal("7000.00"),
                "PROCESSING_ERROR",
                "Database operation failed",
                23L);

        ArgumentCaptor<Transaction> transactionCaptor =
                ArgumentCaptor.forClass(Transaction.class);
        verify(transactionRepository).save(transactionCaptor.capture());
        assertEquals(TransactionStatus.FAILED, transactionCaptor.getValue().getStatus());

        ArgumentCaptor<FailedTransaction> failureCaptor =
                ArgumentCaptor.forClass(FailedTransaction.class);
        verify(failedTransactionRepository).save(failureCaptor.capture());
        assertSame(transactionCaptor.getValue(), failureCaptor.getValue().getTransaction());

        ArgumentCaptor<TransactionAuditLog> auditCaptor =
                ArgumentCaptor.forClass(TransactionAuditLog.class);
        verify(auditLogRepository).save(auditCaptor.capture());
        assertEquals(AuditResult.FAILED, auditCaptor.getValue().getResult());
        assertEquals(23L, auditCaptor.getValue().getDurationMs());
    }
}
