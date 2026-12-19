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
    void shouldReturnSingleLatestTransactionAcrossAllOwnedAccountsAndTypes() {
        Customer customer = new Customer();
        customer.setCustomerId(42L);
        customer.setFirstName("Test");
        customer.setLastName("Customer");
        customer.setEmail("test@example.com");
        customer.setPhone("5551234567");

        Account firstAccount = account(100L, "BANK-100", customer);
        Account secondAccount = account(200L, "BANK-200", customer);

        Transaction latestTransaction = transaction(
                5L, "TXN-5", TransactionType.TRANSFER,
                firstAccount, secondAccount);
        latestTransaction.setStatus(TransactionStatus.REJECTED);
        latestTransaction.setFailureReason("Account is frozen");

        Pageable requestedPage = PageRequest.of(
                0,
                1,
                Sort.by(
                        Sort.Order.desc("createdAt"),
                        Sort.Order.desc("transactionId")));

        when(accountRepository.findByCustomerCustomerId(42L))
                .thenReturn(List.of(firstAccount, secondAccount));
        when(transactionRepository.findByCustomerId(42L, requestedPage))
                .thenReturn(new PageImpl<>(List.of(latestTransaction), requestedPage, 8));

        var response = dashboardService.getDashboard(customer);

        assertEquals(2, response.accounts().size());
        assertEquals(1, response.recentTransactions().size());
        assertEquals("TXN-5",
                response.recentTransactions().get(0).transactionReference());
        assertEquals("TRANSFER",
                response.recentTransactions().get(0).transactionType());
        assertEquals("REJECTED",
                response.recentTransactions().get(0).status());
        assertEquals("Account is frozen",
                response.recentTransactions().get(0).failureReason());

        ArgumentCaptor<Pageable> pageableCaptor =
                ArgumentCaptor.forClass(Pageable.class);
        verify(transactionRepository)
                .findByCustomerId(org.mockito.ArgumentMatchers.eq(42L),
                        pageableCaptor.capture());
        assertEquals(1, pageableCaptor.getValue().getPageSize());
        assertEquals(
                Sort.Direction.DESC,
                pageableCaptor.getValue().getSort()
                        .getOrderFor("createdAt").getDirection());
        assertEquals(
                Sort.Direction.DESC,
                pageableCaptor.getValue().getSort()
                        .getOrderFor("transactionId").getDirection());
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
