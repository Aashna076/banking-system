
package com.banking.transaction.service;

import com.banking.transaction.dto.RegisterRequest;
import com.banking.transaction.entity.Customer;
import com.banking.transaction.entity.User;
import com.banking.transaction.entity.UserRole;
import com.banking.transaction.repository.CustomerRepository;
import com.banking.transaction.repository.UserRepository;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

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

        userRepository.save(user);
    }
}
