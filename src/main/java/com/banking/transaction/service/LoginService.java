
package com.banking.transaction.service;

import com.banking.transaction.dto.LoginRequest;
import com.banking.transaction.dto.LoginResponse;
import com.banking.transaction.entity.User;
import com.banking.transaction.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;

/**
 * Authenticates user credentials via Spring Security and issues stateless JWTs
 * without logging passwords, hashes, tokens, or unmasked email identifiers.
 */
@Service
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class LoginService {

    private static final Logger LOGGER =
            LoggerFactory.getLogger(LoginService.class);

    private final AuthenticationManager authenticationManager;
    private final UserRepository userRepository;
    private final JwtService jwtService;

    public LoginService(
            AuthenticationManager authenticationManager,
            UserRepository userRepository,
            JwtService jwtService) {

        this.authenticationManager = authenticationManager;
        this.userRepository = userRepository;
        this.jwtService = jwtService;
    }

    public LoginResponse login(LoginRequest request) {
        long startTime = System.nanoTime();
        String email = request.getEmail().trim().toLowerCase();

        Authentication authentication;
        try {
            authentication = authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(
                            email,
                            request.getPassword()
                    )
            );
        } catch (AuthenticationException exception) {
            LOGGER.warn(
                    "operation=LOGIN result=REJECTED reason=authentication_failed durationMs={}",
                    (System.nanoTime() - startTime) / 1_000_000);
            throw exception;
        }

        UserDetails userDetails =
                (UserDetails) authentication.getPrincipal();

        User user = userRepository.findByEmail(email)
                .orElseThrow(() ->
                        new IllegalArgumentException("User not found"));

        String token = jwtService.generateToken(userDetails);

        Long customerId = user.getCustomer() != null
                ? user.getCustomer().getCustomerId()
                : null;

        LOGGER.info(
                "operation=LOGIN userId={} role={} customerId={} result=SUCCESS durationMs={}",
                user.getUserId(),
                user.getRole().name(),
                customerId,
                (System.nanoTime() - startTime) / 1_000_000);

        return new LoginResponse(
                token,
                user.getEmail(),
                user.getRole().name(),
                customerId
        );
    }
}
