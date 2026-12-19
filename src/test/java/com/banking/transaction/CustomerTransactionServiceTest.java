package com.banking.transaction;

import com.banking.transaction.dto.TransactionRequest;
import com.banking.transaction.dto.TransferRequest;
import com.banking.transaction.entity.Account;
import com.banking.transaction.entity.AccountStatus;
import com.banking.transaction.entity.Customer;
import com.banking.transaction.entity.Transaction;
import com.banking.transaction.entity.TransactionStatus;
import com.banking.transaction.entity.TransactionType;
import com.banking.transaction.exception.AccountOwnershipException;
import com.banking.transaction.exception.DuplicateTransactionException;
import com.banking.transaction.exception.InvalidTransactionException;
import com.banking.transaction.repository.AccountRepository;
import com.banking.transaction.repository.TransactionRepository;
import com.banking.transaction.service.CustomerTransactionService;
import com.banking.transaction.service.TransactionExecutionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CustomerTransactionServiceTest {

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private TransactionRepository transactionRepository;

    @Mock
    private TransactionExecutionService executionService;

    @InjectMocks
    private CustomerTransactionService customerTransactionService;

    private Customer owner;
    private Account account;

    @BeforeEach
    void setUp() {
        owner = new Customer();
        owner.setCustomerId(10L);

        account = new Account();
        account.setAccountId(100L);
        account.setAccountNumber("BANK100");
        account.setCustomer(owner);
        account.setStatus(AccountStatus.ACTIVE);
        account.setBalance(new BigDecimal("5000.00"));
    }

    @Test
    void shouldRejectAccountOwnedByAnotherCustomer() {
        Customer otherCustomer = new Customer();
        otherCustomer.setCustomerId(11L);
        account.setCustomer(otherCustomer);

        when(accountRepository.findById(100L))
                .thenReturn(Optional.of(account));

        TransactionRequest request = new TransactionRequest(
                100L,
                "KEY-OWNERSHIP",
                new BigDecimal("100.00"));

        assertThrows(
                AccountOwnershipException.class,
                () -> customerTransactionService.withdraw(10L, request));

        verify(executionService, never())
                .executeWithdrawal(
                        anyString(), anyString(), anyLong(), any());
    }

    @Test
    void shouldRejectTransferWhenSourceIsOwnedByAnotherCustomer() {
        Customer otherCustomer = new Customer();
        otherCustomer.setCustomerId(11L);
        account.setCustomer(otherCustomer);

        when(accountRepository.findById(100L))
                .thenReturn(Optional.of(account));

        assertThrows(
                AccountOwnershipException.class,
                () -> customerTransactionService.transfer(
                        10L,
                        new TransferRequest(
                                100L, "BANK200", "KEY-UNAUTHORIZED",
                                new BigDecimal("100.00"))));

        verify(accountRepository, never()).findByAccountNumber(anyString());
        verify(executionService, never()).executeTransfer(
                anyString(), anyString(), anyLong(), anyLong(), any());
    }

    @Test
    void shouldAllowTransferToAnotherCustomersActiveAccount() {
        Customer otherCustomer = new Customer();
        otherCustomer.setCustomerId(11L);
        Account destination = new Account();
        destination.setAccountId(200L);
        destination.setAccountNumber("BANK200");
        destination.setCustomer(otherCustomer);
        destination.setStatus(AccountStatus.ACTIVE);

        BigDecimal amount = new BigDecimal("100.00");
        when(accountRepository.findById(100L))
                .thenReturn(Optional.of(account));
        when(accountRepository.findByAccountNumber("BANK200"))
                .thenReturn(Optional.of(destination));
        when(transactionRepository.findByIdempotencyKey("KEY-CROSS"))
                .thenReturn(Optional.empty());
        when(transactionRepository.existsByTransactionReference(anyString()))
                .thenReturn(false);
        when(executionService.executeTransfer(
                anyString(), eq("KEY-CROSS"), eq(100L), eq(200L), eq(amount)))
                .thenAnswer(invocation -> transaction(
                        invocation.getArgument(0),
                        TransactionType.TRANSFER,
                        account,
                        destination,
                        amount));

        var response = customerTransactionService.transfer(
                10L,
                new TransferRequest(100L, "BANK200", "KEY-CROSS", amount));

        assertEquals("TRANSFER", response.transactionType());
        assertTrue(response.transactionReference().matches("TXN-[0-9A-F]{32}"));
        assertEquals("BANK100", response.fromAccountNumber());
        assertEquals("BANK200", response.toAccountNumber());
        verify(executionService).executeTransfer(
                anyString(), eq("KEY-CROSS"), eq(100L), eq(200L), eq(amount));
    }

    @Test
    void shouldRejectTransferToSameAccount() {
        when(accountRepository.findById(100L))
                .thenReturn(Optional.of(account));
        when(accountRepository.findByAccountNumber("BANK100"))
                .thenReturn(Optional.of(account));

        assertThrows(
                InvalidTransactionException.class,
                () -> customerTransactionService.transfer(
                        10L,
                        new TransferRequest(
                                100L, "BANK100", "KEY-SAME",
                                new BigDecimal("100.00"))));

        verify(executionService, never()).executeTransfer(
                anyString(), anyString(), anyLong(), anyLong(), any());
    }

    @Test
    void shouldDelegateFrozenSourceAndDestinationTransfersForRejectionPersistence() {
        Account destination = new Account();
        destination.setAccountId(200L);
        destination.setAccountNumber("BANK200");
        destination.setCustomer(owner);
        destination.setStatus(AccountStatus.ACTIVE);
        BigDecimal amount = new BigDecimal("100.00");

        account.setStatus(AccountStatus.FROZEN);
        when(accountRepository.findById(100L))
                .thenReturn(Optional.of(account));
        when(accountRepository.findByAccountNumber("BANK200"))
                .thenReturn(Optional.of(destination));
        when(transactionRepository.findByIdempotencyKey(anyString()))
                .thenReturn(Optional.empty());
        when(transactionRepository.existsByTransactionReference(anyString()))
                .thenReturn(false);
        when(executionService.executeTransfer(
                anyString(), eq("KEY-INACTIVE-SOURCE"), eq(100L), eq(200L),
                eq(amount)))
                .thenThrow(new InvalidTransactionException("Account is frozen"));

        InvalidTransactionException sourceEx = assertThrows(
                InvalidTransactionException.class,
                () -> customerTransactionService.transfer(
                        10L,
                        new TransferRequest(
                                100L, "BANK200", "KEY-INACTIVE-SOURCE",
                                amount)));
        assertEquals("Account is frozen", sourceEx.getMessage());

        account.setStatus(AccountStatus.ACTIVE);
        destination.setStatus(AccountStatus.FROZEN);
        when(executionService.executeTransfer(
                anyString(), eq("KEY-INACTIVE-DESTINATION"), eq(100L), eq(200L),
                eq(amount)))
                .thenThrow(new InvalidTransactionException(
                        "Destination account is frozen"));

        InvalidTransactionException destEx = assertThrows(
                InvalidTransactionException.class,
                () -> customerTransactionService.transfer(
                        10L,
                        new TransferRequest(
                                100L, "BANK200", "KEY-INACTIVE-DESTINATION",
                                amount)));
        assertEquals("Destination account is frozen", destEx.getMessage());

        verify(executionService).executeTransfer(
                anyString(), eq("KEY-INACTIVE-SOURCE"), eq(100L), eq(200L),
                eq(amount));
        verify(executionService).executeTransfer(
                anyString(), eq("KEY-INACTIVE-DESTINATION"), eq(100L), eq(200L),
                eq(amount));
    }

    @Test
    void shouldDelegateFrozenDepositAndWithdrawalForRejectionPersistenceAndReplayIdempotently() {
        account.setStatus(AccountStatus.FROZEN);
        BigDecimal amount = new BigDecimal("100.00");
        when(accountRepository.findById(100L))
                .thenReturn(Optional.of(account));
        when(transactionRepository.findByIdempotencyKey("KEY-FROZEN-DEP"))
                .thenReturn(Optional.empty());
        when(transactionRepository.findByIdempotencyKey("KEY-FROZEN-WD"))
                .thenReturn(Optional.empty());
        when(transactionRepository.existsByTransactionReference(anyString()))
                .thenReturn(false);
        when(executionService.executeDeposit(
                anyString(), eq("KEY-FROZEN-DEP"), eq(100L), eq(amount)))
                .thenThrow(new InvalidTransactionException("Account is frozen"));
        when(executionService.executeWithdrawal(
                anyString(), eq("KEY-FROZEN-WD"), eq(100L), eq(amount)))
                .thenThrow(new InvalidTransactionException("Account is frozen"));

        InvalidTransactionException depositEx = assertThrows(
                InvalidTransactionException.class,
                () -> customerTransactionService.deposit(
                        10L,
                        new TransactionRequest(
                                100L, "KEY-FROZEN-DEP", amount)));
        assertEquals("Account is frozen", depositEx.getMessage());

        InvalidTransactionException withdrawEx = assertThrows(
                InvalidTransactionException.class,
                () -> customerTransactionService.withdraw(
                        10L,
                        new TransactionRequest(
                                100L, "KEY-FROZEN-WD", amount)));
        assertEquals("Account is frozen", withdrawEx.getMessage());

        verify(executionService).executeDeposit(
                anyString(), eq("KEY-FROZEN-DEP"), eq(100L), eq(amount));
        verify(executionService).executeWithdrawal(
                anyString(), eq("KEY-FROZEN-WD"), eq(100L), eq(amount));

        Transaction persistedRejection = new Transaction();
        persistedRejection.setTransactionReference("TXN-FROZEN-1");
        persistedRejection.setToAccount(account);
        persistedRejection.setTransactionType(TransactionType.DEPOSIT);
        persistedRejection.setAmount(amount);
        persistedRejection.setStatus(TransactionStatus.REJECTED);
        persistedRejection.setFailureReason("Account is frozen");
        when(transactionRepository.findByIdempotencyKey("KEY-FROZEN-DEP"))
                .thenReturn(Optional.of(persistedRejection));

        InvalidTransactionException replayedEx = assertThrows(
                InvalidTransactionException.class,
                () -> customerTransactionService.deposit(
                        10L,
                        new TransactionRequest(
                                100L, "KEY-FROZEN-DEP", amount)));
        assertEquals("Account is frozen", replayedEx.getMessage());
        verifyNoMoreInteractions(executionService);
    }

    @Test
    void shouldExecuteDepositForOwnedActiveAccount() {
        TransactionRequest request = new TransactionRequest(
                100L,
                "KEY-DEPOSIT",
                new BigDecimal("500.00"));

        Transaction transaction = new Transaction();
        transaction.setTransactionId(1L);
        transaction.setTransactionReference("TXN-GENERATED-1");
        transaction.setIdempotencyKey("KEY-DEPOSIT");
        transaction.setToAccount(account);
        transaction.setTransactionType(TransactionType.DEPOSIT);
        transaction.setAmount(new BigDecimal("500.00"));
        transaction.setStatus(TransactionStatus.SUCCESS);

        when(accountRepository.findById(100L))
                .thenReturn(Optional.of(account));
        when(transactionRepository.findByIdempotencyKey("KEY-DEPOSIT"))
                .thenReturn(Optional.empty());
        when(transactionRepository.existsByTransactionReference(anyString()))
                .thenReturn(false);
        when(executionService.executeDeposit(
                anyString(),
                eq("KEY-DEPOSIT"),
                eq(100L),
                eq(new BigDecimal("500.00"))))
                .thenReturn(transaction);

        var response = customerTransactionService.deposit(10L, request);

        assertEquals("TXN-GENERATED-1", response.transactionReference());
        assertEquals("DEPOSIT", response.transactionType());
    }

    @Test
    void shouldGenerateDifferentReferencesForAllTransactionTypes() {
        Account destination = new Account();
        destination.setAccountId(200L);
        destination.setAccountNumber("BANK200");
        destination.setCustomer(owner);
        destination.setStatus(AccountStatus.ACTIVE);

        BigDecimal depositAmount = new BigDecimal("100.00");
        BigDecimal withdrawalAmount = new BigDecimal("50.00");
        BigDecimal transferAmount = new BigDecimal("25.00");

        when(accountRepository.findById(100L))
                .thenReturn(Optional.of(account));
        when(accountRepository.findByAccountNumber("BANK200"))
                .thenReturn(Optional.of(destination));
        when(transactionRepository.findByIdempotencyKey(anyString()))
                .thenReturn(Optional.empty());
        when(transactionRepository.existsByTransactionReference(anyString()))
                .thenReturn(false);
        when(executionService.executeDeposit(
                anyString(), eq("KEY-DEPOSIT-ALL"), eq(100L), eq(depositAmount)))
                .thenAnswer(invocation -> transaction(
                        invocation.getArgument(0),
                        TransactionType.DEPOSIT,
                        null,
                        account,
                        depositAmount));
        when(executionService.executeWithdrawal(
                anyString(), eq("KEY-WITHDRAW-ALL"), eq(100L),
                eq(withdrawalAmount)))
                .thenAnswer(invocation -> transaction(
                        invocation.getArgument(0),
                        TransactionType.WITHDRAWAL,
                        account,
                        null,
                        withdrawalAmount));
        when(executionService.executeTransfer(
                anyString(), eq("KEY-TRANSFER-ALL"), eq(100L), eq(200L),
                eq(transferAmount)))
                .thenAnswer(invocation -> transaction(
                        invocation.getArgument(0),
                        TransactionType.TRANSFER,
                        account,
                        destination,
                        transferAmount));

        var deposit = customerTransactionService.deposit(
                10L,
                new TransactionRequest(100L, "KEY-DEPOSIT-ALL", depositAmount));
        var withdrawal = customerTransactionService.withdraw(
                10L,
                new TransactionRequest(
                        100L, "KEY-WITHDRAW-ALL", withdrawalAmount));
        var transfer = customerTransactionService.transfer(
                10L,
                new TransferRequest(
                        100L, "BANK200", "KEY-TRANSFER-ALL", transferAmount));

        Set<String> references = new HashSet<>(List.of(
                deposit.transactionReference(),
                withdrawal.transactionReference(),
                transfer.transactionReference()));
        assertEquals(3, references.size());
        assertTrue(references.stream().allMatch(reference ->
                reference.matches("TXN-[0-9A-F]{32}")));
    }

    @Test
    void shouldGenerateDistinctReferencesForConcurrentTransactions()
            throws Exception {
        int transactionCount = 24;
        ExecutorService executor = Executors.newFixedThreadPool(8);
        CountDownLatch ready = new CountDownLatch(8);
        CountDownLatch start = new CountDownLatch(1);

        when(accountRepository.findById(100L))
                .thenReturn(Optional.of(account));
        when(transactionRepository.findByIdempotencyKey(anyString()))
                .thenReturn(Optional.empty());
        when(transactionRepository.existsByTransactionReference(anyString()))
                .thenReturn(false);
        when(executionService.executeDeposit(
                anyString(), anyString(), eq(100L), any(BigDecimal.class)))
                .thenAnswer(invocation -> transaction(
                        invocation.getArgument(0),
                        TransactionType.DEPOSIT,
                        null,
                        account,
                        invocation.getArgument(3)));

        try {
            List<Future<String>> references = java.util.stream.IntStream
                    .range(0, transactionCount)
                    .mapToObj(index -> executor.submit(() -> {
                        ready.countDown();
                        assertTrue(start.await(5, TimeUnit.SECONDS));
                        return customerTransactionService.deposit(
                                10L,
                                new TransactionRequest(
                                        100L,
                                        "KEY-CONCURRENT-" + index,
                                        new BigDecimal("1.00")))
                                .transactionReference();
                    }))
                    .toList();

            assertTrue(ready.await(5, TimeUnit.SECONDS));
            start.countDown();

            Set<String> uniqueReferences = new HashSet<>();
            for (Future<String> reference : references) {
                uniqueReferences.add(reference.get(10, TimeUnit.SECONDS));
            }
            assertEquals(transactionCount, uniqueReferences.size());
        } finally {
            start.countDown();
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(5, TimeUnit.SECONDS));
        }
    }

    @Test
    void shouldReturnSuccessfulTransactionForSameIdempotencyKey() {
        TransactionRequest request = new TransactionRequest(
                100L, "KEY-RETRY", new BigDecimal("125.00"));
        Transaction previous = new Transaction();
        previous.setTransactionId(20L);
        previous.setTransactionReference("TXN-ORIGINAL");
        previous.setIdempotencyKey("KEY-RETRY");
        previous.setToAccount(account);
        previous.setTransactionType(TransactionType.DEPOSIT);
        previous.setAmount(new BigDecimal("125.00"));
        previous.setStatus(TransactionStatus.SUCCESS);

        when(accountRepository.findById(100L))
                .thenReturn(Optional.of(account));
        when(transactionRepository.findByIdempotencyKey("KEY-RETRY"))
                .thenReturn(Optional.of(previous));

        var response = customerTransactionService.deposit(10L, request);

        assertEquals("TXN-ORIGINAL", response.transactionReference());
        assertEquals(20L, response.transactionId());
        verify(executionService, never()).executeDeposit(
                anyString(), anyString(), anyLong(), any());
    }

    @Test
    void shouldRetryTransactionReferenceDatabaseCollision() {
        TransactionRequest request = new TransactionRequest(
                100L, "KEY-COLLISION", new BigDecimal("50.00"));
        Transaction transaction = new Transaction();
        transaction.setTransactionId(5L);
        transaction.setTransactionReference("TXN-RETRIED");
        transaction.setToAccount(account);
        transaction.setTransactionType(TransactionType.DEPOSIT);
        transaction.setAmount(new BigDecimal("50.00"));
        transaction.setStatus(TransactionStatus.SUCCESS);

        when(accountRepository.findById(100L))
                .thenReturn(Optional.of(account));
        when(transactionRepository.findByIdempotencyKey("KEY-COLLISION"))
                .thenReturn(Optional.empty());
        when(transactionRepository.existsByTransactionReference(anyString()))
                .thenReturn(false, true, false);
        when(executionService.executeDeposit(
                anyString(), eq("KEY-COLLISION"), eq(100L),
                eq(new BigDecimal("50.00"))))
                .thenThrow(new DataIntegrityViolationException(
                        "Duplicate transaction reference"))
                .thenReturn(transaction);

        var response = customerTransactionService.deposit(10L, request);

        assertEquals("TXN-RETRIED", response.transactionReference());
        verify(transactionRepository, times(3))
                .existsByTransactionReference(anyString());
        verify(executionService, times(2)).executeDeposit(
                anyString(), eq("KEY-COLLISION"), eq(100L),
                eq(new BigDecimal("50.00")));
    }

    @Test
    void shouldRejectIdempotencyKeyReusedWithDifferentAmount() {
        TransactionRequest request = new TransactionRequest(
                100L, "KEY-RETRY", new BigDecimal("200.00"));
        Transaction previous = new Transaction();
        previous.setTransactionReference("TXN-ORIGINAL");
        previous.setToAccount(account);
        previous.setTransactionType(TransactionType.DEPOSIT);
        previous.setAmount(new BigDecimal("125.00"));
        previous.setStatus(TransactionStatus.SUCCESS);

        when(accountRepository.findById(100L))
                .thenReturn(Optional.of(account));
        when(transactionRepository.findByIdempotencyKey("KEY-RETRY"))
                .thenReturn(Optional.of(previous));

        assertThrows(
                DuplicateTransactionException.class,
                () -> customerTransactionService.deposit(10L, request));
    }

    @Test
    void shouldRejectIdempotencyKeyReusedWithDifferentTransactionType() {
        TransactionRequest request = new TransactionRequest(
                100L, "KEY-RETRY", new BigDecimal("125.00"));
        Transaction previous = new Transaction();
        previous.setTransactionReference("TXN-ORIGINAL");
        previous.setToAccount(account);
        previous.setTransactionType(TransactionType.DEPOSIT);
        previous.setAmount(new BigDecimal("125.00"));
        previous.setStatus(TransactionStatus.SUCCESS);

        when(accountRepository.findById(100L))
                .thenReturn(Optional.of(account));
        when(transactionRepository.findByIdempotencyKey("KEY-RETRY"))
                .thenReturn(Optional.of(previous));

        assertThrows(
                DuplicateTransactionException.class,
                () -> customerTransactionService.withdraw(10L, request));

        verify(executionService, never()).executeWithdrawal(
                anyString(), anyString(), anyLong(), any());
    }

    @Test
    void shouldRejectIdempotencyKeyReusedWithDifferentAccount() {
        Account secondAccount = new Account();
        secondAccount.setAccountId(200L);
        secondAccount.setAccountNumber("BANK200");
        secondAccount.setCustomer(owner);
        secondAccount.setStatus(AccountStatus.ACTIVE);

        TransactionRequest request = new TransactionRequest(
                200L, "KEY-RETRY", new BigDecimal("125.00"));
        Transaction previous = new Transaction();
        previous.setTransactionReference("TXN-ORIGINAL");
        previous.setToAccount(account);
        previous.setTransactionType(TransactionType.DEPOSIT);
        previous.setAmount(new BigDecimal("125.00"));
        previous.setStatus(TransactionStatus.SUCCESS);

        when(accountRepository.findById(200L))
                .thenReturn(Optional.of(secondAccount));
        when(transactionRepository.findByIdempotencyKey("KEY-RETRY"))
                .thenReturn(Optional.of(previous));

        assertThrows(
                DuplicateTransactionException.class,
                () -> customerTransactionService.deposit(10L, request));

        verify(executionService, never()).executeDeposit(
                anyString(), anyString(), anyLong(), any());
    }

    @Test
    void shouldRejectDepositOnAccountOwnedByAnotherCustomer() {
        Customer otherCustomer = new Customer();
        otherCustomer.setCustomerId(11L);
        account.setCustomer(otherCustomer);

        when(accountRepository.findById(100L))
                .thenReturn(Optional.of(account));

        assertThrows(
                AccountOwnershipException.class,
                () -> customerTransactionService.deposit(
                        10L,
                        new TransactionRequest(
                                100L, "KEY-UNAUTH", new BigDecimal("100.00"))));

        verify(executionService, never()).executeDeposit(
                anyString(), anyString(), anyLong(), any());
    }

    @Test
    void shouldFailWhenTransactionReferenceRetriesAreExhausted() {
        when(accountRepository.findById(100L))
                .thenReturn(Optional.of(account));
        when(transactionRepository.findByIdempotencyKey("KEY-EXHAUST"))
                .thenReturn(Optional.empty());
        when(transactionRepository.existsByTransactionReference(anyString()))
                .thenReturn(true);

        assertThrows(
                IllegalStateException.class,
                () -> customerTransactionService.deposit(
                        10L,
                        new TransactionRequest(
                                100L, "KEY-EXHAUST", new BigDecimal("50.00"))));

        verify(transactionRepository, times(5))
                .existsByTransactionReference(anyString());
        verify(executionService, never()).executeDeposit(
                anyString(), anyString(), anyLong(), any());
    }

    @Test
    void shouldReplayRejectedIdempotentRequestWithoutExecutingAgain() {
        TransactionRequest request = new TransactionRequest(
                100L, "KEY-REJECTED", new BigDecimal("7000.00"));
        Transaction previous = new Transaction();
        previous.setTransactionReference("TXN-REJECTED");
        previous.setFromAccount(account);
        previous.setTransactionType(TransactionType.WITHDRAWAL);
        previous.setAmount(new BigDecimal("7000.00"));
        previous.setStatus(TransactionStatus.REJECTED);
        previous.setFailureReason("Insufficient balance");

        when(accountRepository.findById(100L))
                .thenReturn(Optional.of(account));
        when(transactionRepository.findByIdempotencyKey("KEY-REJECTED"))
                .thenReturn(Optional.of(previous));

        InvalidTransactionException exception = assertThrows(
                InvalidTransactionException.class,
                () -> customerTransactionService.withdraw(10L, request));

        assertEquals("Insufficient balance", exception.getMessage());
        verify(executionService, never()).executeWithdrawal(
                anyString(), anyString(), anyLong(), any());
    }

    @Test
    void shouldMapFailedAndRejectedFailureReasonsInPagedHistory() {
        var pageable = PageRequest.of(
                0, 10,
                Sort.by(
                        Sort.Order.desc("createdAt"),
                        Sort.Order.desc("transactionId")));
        Transaction failed = transaction(
                "TXN-FAIL-1", TransactionType.WITHDRAWAL, account, null,
                new BigDecimal("250.00"));
        failed.setTransactionId(2L);
        failed.setStatus(TransactionStatus.FAILED);
        failed.setFailureReason("Processing outage");

        Transaction rejected = transaction(
                "TXN-REJ-1", TransactionType.DEPOSIT, null, account,
                new BigDecimal("100.00"));
        rejected.setTransactionId(1L);
        rejected.setStatus(TransactionStatus.REJECTED);
        rejected.setFailureReason("Account is frozen");

        when(transactionRepository.findCustomerTransactions(
                10L, null, null, null, pageable))
                .thenReturn(new PageImpl<>(List.of(failed, rejected), pageable, 2));

        var result = customerTransactionService.getHistory(
                10L, pageable, null, null, null);

        assertEquals(10, result.getSize());
        assertEquals(2, result.getTotalElements());
        assertEquals("FAILED", result.getContent().get(0).status());
        assertEquals("Processing outage",
                result.getContent().get(0).failureReason());
        assertEquals("REJECTED", result.getContent().get(1).status());
        assertEquals("Account is frozen",
                result.getContent().get(1).failureReason());
    }

    @Test
    void shouldFilterHistoryByTypeStatusAndNormalizedReference() {
        var pageable = PageRequest.of(
                0, 20, Sort.by(Sort.Direction.DESC, "createdAt"));
        when(transactionRepository.findCustomerTransactions(
                10L,
                TransactionType.TRANSFER,
                TransactionStatus.SUCCESS,
                "txn-ref",
                pageable))
                .thenReturn(new PageImpl<>(List.of(), pageable, 0));

        var result = customerTransactionService.getHistory(
                10L,
                pageable,
                TransactionType.TRANSFER,
                TransactionStatus.SUCCESS,
                " TxN-Ref ");

        assertTrue(result.isEmpty());
        verify(transactionRepository).findCustomerTransactions(
                10L,
                TransactionType.TRANSFER,
                TransactionStatus.SUCCESS,
                "txn-ref",
                pageable);
    }

    @Test
    void shouldRejectOverlongReferenceSearchBeforeRepositoryAccess() {
        var pageable = PageRequest.of(
                0, 20, Sort.by(Sort.Direction.DESC, "createdAt"));

        assertThrows(
                InvalidTransactionException.class,
                () -> customerTransactionService.getHistory(
                        10L,
                        pageable,
                        null,
                        null,
                        "x".repeat(51)));

        verifyNoInteractions(transactionRepository);
    }

    private Transaction transaction(
            String reference,
            TransactionType type,
            Account fromAccount,
            Account toAccount,
            BigDecimal amount) {
        Transaction transaction = new Transaction();
        transaction.setTransactionReference(reference);
        transaction.setTransactionType(type);
        transaction.setFromAccount(fromAccount);
        transaction.setToAccount(toAccount);
        transaction.setAmount(amount);
        transaction.setStatus(TransactionStatus.SUCCESS);
        return transaction;
    }
}
