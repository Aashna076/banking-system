package com.banking.transaction;

import com.banking.transaction.entity.Account;
import com.banking.transaction.entity.AccountStatus;
import com.banking.transaction.entity.AccountType;
import com.banking.transaction.entity.Customer;
import com.banking.transaction.entity.Transaction;
import com.banking.transaction.entity.TransactionStatus;
import com.banking.transaction.entity.TransactionType;
import com.banking.transaction.repository.AccountRepository;
import com.banking.transaction.repository.TransactionRepository;
import com.banking.transaction.service.CustomerDashboardService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CustomerDashboardServiceTest {

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private TransactionRepository transactionRepository;

    @InjectMocks
    private CustomerDashboardService dashboardService;

    @Test
    void shouldReturnLatestFiveTransactionsAcrossAllOwnedAccountsAndTypes() {
        Customer customer = new Customer();
        customer.setCustomerId(42L);
        customer.setFirstName("Test");
        customer.setLastName("Customer");
        customer.setEmail("test@example.com");
        customer.setPhone("5551234567");

        Account firstAccount = account(100L, "BANK-100", customer);
        Account secondAccount = account(200L, "BANK-200", customer);
        Account otherAccount = account(300L, "BANK-300", new Customer());

        List<Transaction> latestTransactions = List.of(
                transaction(1L, "TXN-1", TransactionType.DEPOSIT,
                        null, firstAccount),
                transaction(2L, "TXN-2", TransactionType.WITHDRAWAL,
                        secondAccount, null),
                transaction(3L, "TXN-3", TransactionType.TRANSFER,
                        firstAccount, otherAccount),
                transaction(4L, "TXN-4", TransactionType.TRANSFER,
                        otherAccount, secondAccount),
                transaction(5L, "TXN-5", TransactionType.DEPOSIT,
                        null, secondAccount));
        Pageable requestedPage = PageRequest.of(
                0, 5, Sort.by(Sort.Direction.DESC, "createdAt"));

        when(accountRepository.findByCustomerCustomerId(42L))
                .thenReturn(List.of(firstAccount, secondAccount));
        when(transactionRepository.findByCustomerId(42L, requestedPage))
                .thenReturn(new PageImpl<>(latestTransactions, requestedPage, 8));

        var response = dashboardService.getDashboard(customer);

        assertEquals(2, response.accounts().size());
        assertEquals(5, response.recentTransactions().size());
        assertEquals(
                List.of("DEPOSIT", "WITHDRAWAL", "TRANSFER", "TRANSFER", "DEPOSIT"),
                response.recentTransactions().stream()
                        .map(transaction -> transaction.transactionType())
                        .toList());
        assertEquals(
                List.of("TXN-1", "TXN-2", "TXN-3", "TXN-4", "TXN-5"),
                response.recentTransactions().stream()
                        .map(transaction -> transaction.transactionReference())
                        .toList());

        ArgumentCaptor<Pageable> pageableCaptor =
                ArgumentCaptor.forClass(Pageable.class);
        verify(transactionRepository)
                .findByCustomerId(org.mockito.ArgumentMatchers.eq(42L),
                        pageableCaptor.capture());
        assertEquals(5, pageableCaptor.getValue().getPageSize());
        assertEquals(
                Sort.Direction.DESC,
                pageableCaptor.getValue().getSort()
                        .getOrderFor("createdAt").getDirection());
    }

    private Account account(Long id, String number, Customer customer) {
        Account account = new Account();
        account.setAccountId(id);
        account.setAccountNumber(number);
        account.setCustomer(customer);
        account.setAccountType(AccountType.SAVINGS);
        account.setStatus(AccountStatus.ACTIVE);
        account.setBalance(BigDecimal.ZERO);
        return account;
    }

    private Transaction transaction(
            Long id,
            String reference,
            TransactionType type,
            Account fromAccount,
            Account toAccount) {
        Transaction transaction = new Transaction();
        transaction.setTransactionId(id);
        transaction.setTransactionReference(reference);
        transaction.setTransactionType(type);
        transaction.setFromAccount(fromAccount);
        transaction.setToAccount(toAccount);
        transaction.setAmount(new BigDecimal("10.00"));
        transaction.setStatus(TransactionStatus.SUCCESS);
        return transaction;
    }
}
