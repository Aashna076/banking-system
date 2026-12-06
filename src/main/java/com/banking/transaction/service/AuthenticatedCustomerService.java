package com.banking.transaction.service;

import com.banking.transaction.entity.Customer;
import com.banking.transaction.entity.User;
import com.banking.transaction.repository.UserRepository;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;

/**
 * Resolves the {@link Customer} entity associated with the authenticated principal.
 */
@Service
public class AuthenticatedCustomerService {

    private final UserRepository userRepository;

    public AuthenticatedCustomerService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    public Customer getAuthenticatedCustomer(Authentication authentication) {
        User user = userRepository.findByEmail(authentication.getName())
                .orElseThrow(() ->
                        new IllegalArgumentException("Authenticated user not found"));

        if (user.getCustomer() == null) {
            throw new IllegalStateException(
                    "No customer profile is linked to this account");
        }

        return user.getCustomer();
    }
}
