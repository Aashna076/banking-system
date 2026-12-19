
package com.banking.transaction.service;

import com.banking.transaction.dto.RegisterRequest;
import com.banking.transaction.entity.Customer;
import com.banking.transaction.entity.User;
import com.banking.transaction.entity.UserRole;
import com.banking.transaction.repository.CustomerRepository;
import com.banking.transaction.repository.UserRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Registers customer profiles together with their authentication identity in
 * a single atomic transaction so neither table can end up orphaned.
 */
@Service
public class AuthService {

    private static final Logger LOGGER =
            LoggerFactory.getLogger(AuthService.class);

    private final CustomerRepository customerRepository;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public AuthService(
            CustomerRepository customerRepository,
            UserRepository userRepository,
            PasswordEncoder passwordEncoder) {

        this.customerRepository = customerRepository;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional
    public void registerCustomer(RegisterRequest request) {

        String email = request.getEmail()
                .trim()
                .toLowerCase();

        if (userRepository.existsByEmail(email)
                || customerRepository.existsByEmail(email)) {
            LOGGER.warn("operation=REGISTER result=REJECTED reason=duplicate_email");
            throw new IllegalArgumentException(
                    "An account with this email already exists");
        }

        Customer customer = new Customer();

        customer.setFirstName(request.getFirstName().trim());
        customer.setLastName(request.getLastName().trim());
        customer.setEmail(email);
        customer.setPhone(request.getPhone());
        Customer savedCustomer = customerRepository.save(customer);

        User user = new User();

        user.setEmail(email);
        user.setPassword(
                passwordEncoder.encode(request.getPassword()));
        user.setRole(UserRole.CUSTOMER);
        user.setCustomer(savedCustomer);
        user.setEnabled(true);

        User savedUser = userRepository.save(user);
        LOGGER.info(
                "operation=REGISTER customerId={} userId={} result=SUCCESS",
                savedCustomer.getCustomerId(),
                savedUser.getUserId());
    }
}
