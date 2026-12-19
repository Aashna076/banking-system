
package com.banking.transaction;

import com.banking.transaction.entity.Account;
import com.banking.transaction.entity.AccountStatus;
import com.banking.transaction.entity.AccountType;
import com.banking.transaction.entity.Customer;
import com.banking.transaction.entity.Transaction;
import com.banking.transaction.entity.TransactionStatus;
import com.banking.transaction.entity.TransactionType;
import com.banking.transaction.entity.TransactionAuditLog;

import com.banking.transaction.exception.InsufficientBalanceException;
import com.banking.transaction.exception.InvalidTransactionException;

import com.banking.transaction.repository.AccountRepository;
import com.banking.transaction.repository.TransactionRepository;
import com.banking.transaction.repository.TransactionAuditLogRepository;

import com.banking.transaction.service.TransactionService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TransactionServiceTest {

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private TransactionRepository transactionRepository;

    @Mock
    private TransactionAuditLogRepository auditLogRepository;

    @InjectMocks
    private TransactionService transactionService;

    private Account account;

    @BeforeEach
    void setUp() {
        account = new Account();
        account.setAccountId(1L);
        account.setAccountNumber("ACC1001");
        account.setBalance(new BigDecimal("10000.00"));
        account.setStatus(AccountStatus.ACTIVE);
    }

    @Test
    void depositShouldIncreaseBalance() {

        when(transactionRepository.existsByTransactionReference("TXN101"))
                .thenReturn(false);

        when(accountRepository.findByIdForUpdate(1L))
                .thenReturn(Optional.of(account));

        when(transactionRepository.save(any(Transaction.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        Transaction result = transactionService.deposit(
                "TXN101", 1L, new BigDecimal("2000.00"));

        assertEquals(new BigDecimal("12000.00"), account.getBalance());
        assertEquals(TransactionType.DEPOSIT, result.getTransactionType());
        assertEquals(TransactionStatus.SUCCESS, result.getStatus());

        verify(auditLogRepository, times(1))
                .save(any(TransactionAuditLog.class));
    }

    @Test
    void withdrawalShouldDecreaseBalance() {

        when(transactionRepository.existsByTransactionReference("TXN102"))
                .thenReturn(false);

        when(accountRepository.findByIdForUpdate(1L))
                .thenReturn(Optional.of(account));

        when(transactionRepository.save(any(Transaction.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        Transaction result = transactionService.withdraw(
                "TXN102", 1L, new BigDecimal("3000.00"));

        assertEquals(new BigDecimal("7000.00"), account.getBalance());
        assertEquals(TransactionType.WITHDRAWAL, result.getTransactionType());
        assertEquals(TransactionStatus.SUCCESS, result.getStatus());

        verify(auditLogRepository, times(1))
                .save(any(TransactionAuditLog.class));
    }

    @Test
    void withdrawalShouldFailWhenBalanceIsInsufficient() {

        when(transactionRepository.existsByTransactionReference("TXN103"))
                .thenReturn(false);

        when(accountRepository.findByIdForUpdate(1L))
                .thenReturn(Optional.of(account));

        assertThrows(
                InsufficientBalanceException.class,
                () -> transactionService.withdraw(
                        "TXN103", 1L, new BigDecimal("15000.00"))
        );

        assertEquals(new BigDecimal("10000.00"), account.getBalance());

        verify(transactionRepository, never()).save(any(Transaction.class));
        verify(auditLogRepository, never()).save(any(TransactionAuditLog.class));
    }

    @Test
    void rejectsAmountsThatCannotBeStoredExactlyAsCurrency() {
        for (BigDecimal amount : List.of(
                new BigDecimal("1.001"),
                new BigDecimal("10000000000000.00"))) {
            assertThrows(
                    InvalidTransactionException.class,
                    () -> transactionService.deposit(
                            "TXN-INVALID-AMOUNT", 1L, amount));
        }

        verifyNoInteractions(
                transactionRepository,
                accountRepository,
                auditLogRepository);
    }

    @Test
void duplicateTransactionShouldBeRejected() {

    when(transactionRepository.existsByTransactionReference("TXN104"))
            .thenReturn(true);

    assertThrows(
            com.banking.transaction.exception.DuplicateTransactionException.class,
            () -> transactionService.deposit(
                    "TXN104", 1L, new BigDecimal("1000.00"))
    );

    verify(accountRepository, never()).findByIdForUpdate(anyLong());
}

@Test
void shouldThrowExceptionWhenAccountDoesNotExist() {

    when(transactionRepository.existsByTransactionReference("TXN105"))
            .thenReturn(false);

    when(accountRepository.findByIdForUpdate(99L))
            .thenReturn(Optional.empty());

    assertThrows(
            com.banking.transaction.exception.AccountNotFoundException.class,
            () -> transactionService.deposit(
                    "TXN105", 99L, new BigDecimal("1000.00"))
    );
}
@Test
void transferShouldUpdateBothAccountBalances() {

    Account destinationAccount = new Account();
    destinationAccount.setAccountId(2L);
    destinationAccount.setAccountNumber("ACC1002");
    destinationAccount.setBalance(new BigDecimal("5000.00"));
    destinationAccount.setStatus(AccountStatus.ACTIVE);

    when(transactionRepository.existsByTransactionReference("TXN106"))
            .thenReturn(false);

    when(accountRepository.findByIdForUpdate(1L))
            .thenReturn(Optional.of(account));

    when(accountRepository.findByIdForUpdate(2L))
            .thenReturn(Optional.of(destinationAccount));

    when(transactionRepository.save(any(Transaction.class)))
            .thenAnswer(invocation -> invocation.getArgument(0));

    Transaction result = transactionService.transfer(
            "TXN106",
            1L,
            2L,
            new BigDecimal("2000.00")
    );

    assertEquals(new BigDecimal("8000.00"), account.getBalance());
    assertEquals(new BigDecimal("7000.00"), destinationAccount.getBalance());

    assertEquals(TransactionType.TRANSFER, result.getTransactionType());
    assertEquals(TransactionStatus.SUCCESS, result.getStatus());

    verify(auditLogRepository, times(2))
            .save(any(TransactionAuditLog.class));
}

@Test
void currentToSavingsTransferBetweenAccountsOfSameCustomerShouldSucceed() {
    Customer owner = new Customer();
    owner.setCustomerId(10L);
    account.setAccountType(AccountType.CURRENT);
    account.setCustomer(owner);

    Account savings = transferAccount(
            2L, "SAVINGS-2", AccountType.SAVINGS, owner,
            new BigDecimal("5000.00"));
    when(transactionRepository.existsByTransactionReference("TXN-OWN-1"))
            .thenReturn(false);
    when(accountRepository.findByIdForUpdate(1L))
            .thenReturn(Optional.of(account));
    when(accountRepository.findByIdForUpdate(2L))
            .thenReturn(Optional.of(savings));
    when(transactionRepository.save(any(Transaction.class)))
            .thenAnswer(invocation -> invocation.getArgument(0));

    Transaction result = transactionService.transfer(
            "TXN-OWN-1", "KEY-OWN-1", 1L, 2L,
            new BigDecimal("2000.00"));

    assertEquals(new BigDecimal("8000.00"), account.getBalance());
    assertEquals(new BigDecimal("7000.00"), savings.getBalance());
    assertEquals(account, result.getFromAccount());
    assertEquals(savings, result.getToAccount());
    assertEquals("TXN-OWN-1", result.getTransactionReference());
    assertEquals("KEY-OWN-1", result.getIdempotencyKey());
    assertEquals(TransactionType.TRANSFER, result.getTransactionType());
    verify(transactionRepository, times(1)).save(any(Transaction.class));
    verify(auditLogRepository, times(2)).save(any(TransactionAuditLog.class));
}

@Test
void savingsToCurrentTransferBetweenAccountsOfSameCustomerShouldLockById() {
    Customer owner = new Customer();
    owner.setCustomerId(10L);
    account.setAccountId(2L);
    account.setAccountType(AccountType.SAVINGS);
    account.setCustomer(owner);

    Account current = transferAccount(
            1L, "CURRENT-1", AccountType.CURRENT, owner,
            new BigDecimal("5000.00"));
    when(transactionRepository.existsByTransactionReference("TXN-OWN-2"))
            .thenReturn(false);
    when(accountRepository.findByIdForUpdate(1L))
            .thenReturn(Optional.of(current));
    when(accountRepository.findByIdForUpdate(2L))
            .thenReturn(Optional.of(account));
    when(transactionRepository.save(any(Transaction.class)))
            .thenAnswer(invocation -> invocation.getArgument(0));

    Transaction result = transactionService.transfer(
            "TXN-OWN-2", "KEY-OWN-2", 2L, 1L,
            new BigDecimal("1000.00"));

    assertEquals(new BigDecimal("9000.00"), account.getBalance());
    assertEquals(new BigDecimal("6000.00"), current.getBalance());
    assertEquals(account, result.getFromAccount());
    assertEquals(current, result.getToAccount());

    org.mockito.InOrder lockOrder = inOrder(accountRepository);
    lockOrder.verify(accountRepository).findByIdForUpdate(1L);
    lockOrder.verify(accountRepository).findByIdForUpdate(2L);
}

@Test
void transferShouldSupportAccountsOwnedByDifferentCustomers() {
    Customer sourceOwner = new Customer();
    sourceOwner.setCustomerId(10L);
    account.setCustomer(sourceOwner);

    Customer destinationOwner = new Customer();
    destinationOwner.setCustomerId(11L);
    Account destination = transferAccount(
            2L, "OTHER-CUSTOMER", AccountType.SAVINGS, destinationOwner,
            BigDecimal.ZERO);
    when(transactionRepository.existsByTransactionReference("TXN-OTHER"))
            .thenReturn(false);
    when(accountRepository.findByIdForUpdate(1L))
            .thenReturn(Optional.of(account));
    when(accountRepository.findByIdForUpdate(2L))
            .thenReturn(Optional.of(destination));
    when(transactionRepository.save(any(Transaction.class)))
            .thenAnswer(invocation -> invocation.getArgument(0));

    Transaction result = transactionService.transfer(
            "TXN-OTHER", 1L, 2L, new BigDecimal("250.00"));

    assertEquals(new BigDecimal("9750.00"), account.getBalance());
    assertEquals(new BigDecimal("250.00"), destination.getBalance());
    assertEquals(account, result.getFromAccount());
    assertEquals(destination, result.getToAccount());
}

@Test
void transferShouldRejectInsufficientBalanceWithoutSaving() {
    Account destination = transferAccount(
            2L, "ACC1002", AccountType.SAVINGS, null,
            new BigDecimal("5000.00"));
    when(transactionRepository.existsByTransactionReference("TXN-LOW"))
            .thenReturn(false);
    when(accountRepository.findByIdForUpdate(1L))
            .thenReturn(Optional.of(account));
    when(accountRepository.findByIdForUpdate(2L))
            .thenReturn(Optional.of(destination));

    assertThrows(InsufficientBalanceException.class,
            () -> transactionService.transfer(
                    "TXN-LOW", 1L, 2L, new BigDecimal("15000.00")));

    assertEquals(new BigDecimal("10000.00"), account.getBalance());
    assertEquals(new BigDecimal("5000.00"), destination.getBalance());
    verify(transactionRepository, never()).save(any(Transaction.class));
    verify(auditLogRepository, never()).save(any(TransactionAuditLog.class));
}

@Test
void transferShouldRejectInactiveSourceAndDestination() {
    Account destination = transferAccount(
            2L, "ACC1002", AccountType.SAVINGS, null,
            new BigDecimal("5000.00"));
    when(transactionRepository.existsByTransactionReference(anyString()))
            .thenReturn(false);
    when(accountRepository.findByIdForUpdate(1L))
            .thenReturn(Optional.of(account));
    when(accountRepository.findByIdForUpdate(2L))
            .thenReturn(Optional.of(destination));

    account.setStatus(AccountStatus.FROZEN);
    InvalidTransactionException frozenSourceEx = assertThrows(
            InvalidTransactionException.class,
            () -> transactionService.transfer(
                    "TXN-INACTIVE-SOURCE", 1L, 2L,
                    new BigDecimal("100.00")));
    assertEquals("Account is frozen", frozenSourceEx.getMessage());

    account.setStatus(AccountStatus.ACTIVE);
    destination.setStatus(AccountStatus.FROZEN);
    InvalidTransactionException frozenDestEx = assertThrows(
            InvalidTransactionException.class,
            () -> transactionService.transfer(
                    "TXN-INACTIVE-DESTINATION", 1L, 2L,
                    new BigDecimal("100.00")));
    assertEquals("Destination account is frozen", frozenDestEx.getMessage());

    // Reverse lock order (toAccountId < fromAccountId) preserves exact labels
    account.setStatus(AccountStatus.FROZEN);
    destination.setStatus(AccountStatus.ACTIVE);
    InvalidTransactionException reverseDestFrozenEx = assertThrows(
            InvalidTransactionException.class,
            () -> transactionService.transfer(
                    "TXN-REVERSE-DEST-FROZEN", 2L, 1L,
                    new BigDecimal("100.00")));
    assertEquals("Destination account is frozen",
            reverseDestFrozenEx.getMessage());

    verify(transactionRepository, never()).save(any(Transaction.class));
}

@Test
void transferShouldRejectSameSourceAndDestinationAccount() {
    assertThrows(InvalidTransactionException.class,
            () -> transactionService.transfer(
                    "TXN-SAME", 1L, 1L, new BigDecimal("100.00")));

    verify(accountRepository, never()).findByIdForUpdate(anyLong());
    verify(transactionRepository, never()).save(any(Transaction.class));
}

@Test
void depositAndWithdrawShouldRejectInactiveAccounts() {
    account.setStatus(AccountStatus.FROZEN);
    when(transactionRepository.existsByTransactionReference(anyString()))
            .thenReturn(false);
    when(accountRepository.findByIdForUpdate(1L))
            .thenReturn(Optional.of(account));

    InvalidTransactionException frozenDepositEx = assertThrows(
            InvalidTransactionException.class,
            () -> transactionService.deposit(
                    "TXN-INACTIVE-DEP", 1L, new BigDecimal("100.00")));
    assertEquals("Account is frozen", frozenDepositEx.getMessage());

    InvalidTransactionException frozenWithdrawEx = assertThrows(
            InvalidTransactionException.class,
            () -> transactionService.withdraw(
                    "TXN-INACTIVE-WD", 1L, new BigDecimal("100.00")));
    assertEquals("Account is frozen", frozenWithdrawEx.getMessage());

    account.setStatus(AccountStatus.INACTIVE);
    InvalidTransactionException inactiveDepositEx = assertThrows(
            InvalidTransactionException.class,
            () -> transactionService.deposit(
                    "TXN-DISABLED-DEP", 1L, new BigDecimal("100.00")));
    assertEquals("Account is not active", inactiveDepositEx.getMessage());

    InvalidTransactionException inactiveWithdrawEx = assertThrows(
            InvalidTransactionException.class,
            () -> transactionService.withdraw(
                    "TXN-DISABLED-WD", 1L, new BigDecimal("100.00")));
    assertEquals("Account is not active", inactiveWithdrawEx.getMessage());

    assertEquals(new BigDecimal("10000.00"), account.getBalance());
    verify(transactionRepository, never()).save(any(Transaction.class));
    verify(auditLogRepository, never()).save(any(TransactionAuditLog.class));
}

@Test
void withdrawAndTransferShouldRejectNonPositiveAmounts() {
    for (BigDecimal invalidAmount : List.of(
            BigDecimal.ZERO, new BigDecimal("-50.00"))) {
        assertThrows(InvalidTransactionException.class,
                () -> transactionService.withdraw(
                        "TXN-BAD-WD", 1L, invalidAmount));
        assertThrows(InvalidTransactionException.class,
                () -> transactionService.transfer(
                        "TXN-BAD-TR", 1L, 2L, invalidAmount));
    }

    verifyNoInteractions(accountRepository, transactionRepository, auditLogRepository);
}

private Account transferAccount(
        Long id,
        String number,
        AccountType type,
        Customer owner,
        BigDecimal balance) {
    Account transferAccount = new Account();
    transferAccount.setAccountId(id);
    transferAccount.setAccountNumber(number);
    transferAccount.setAccountType(type);
    transferAccount.setCustomer(owner);
    transferAccount.setBalance(balance);
    transferAccount.setStatus(AccountStatus.ACTIVE);
    return transferAccount;
}
}

