package com.banking.transaction.service;

import com.banking.transaction.entity.Customer;
import com.banking.transaction.entity.User;
import com.banking.transaction.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AuthenticatedCustomerServiceTest {

    @Test
    void returnsLinkedCustomerForAuthenticatedUser() {
        UserRepository userRepository = mock(UserRepository.class);
        Customer customer = new Customer();
        customer.setCustomerId(10L);
        User user = new User();
        user.setEmail("customer@example.test");
        user.setCustomer(customer);

        when(userRepository.findByEmail("customer@example.test"))
                .thenReturn(Optional.of(user));

        Authentication auth = new UsernamePasswordAuthenticationToken(
                "customer@example.test", null);
        Customer result = new AuthenticatedCustomerService(userRepository)
                .getAuthenticatedCustomer(auth);

        assertSame(customer, result);
    }

    @Test
    void throwsWhenAuthenticatedUserHasNoLinkedCustomer() {
        UserRepository userRepository = mock(UserRepository.class);
        User adminUser = new User();
        adminUser.setEmail("admin@example.test");
        adminUser.setCustomer(null);

        when(userRepository.findByEmail("admin@example.test"))
                .thenReturn(Optional.of(adminUser));

        Authentication auth = new UsernamePasswordAuthenticationToken(
                "admin@example.test", null);

        assertThrows(IllegalStateException.class,
                () -> new AuthenticatedCustomerService(userRepository)
                        .getAuthenticatedCustomer(auth));
    }
}
