package com.banking.transaction.service;

import io.jsonwebtoken.JwtException;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Base64;

import static org.junit.jupiter.api.Assertions.*;

class JwtServiceTest {

    private static final String TEST_SECRET =
            Base64.getEncoder().encodeToString(
                    "01234567890123456789012345678901".getBytes());

    private static final String OTHER_SECRET =
            Base64.getEncoder().encodeToString(
                    "abcdefghijklmnopqrstuvwxyz012345".getBytes());

    @Test
    void generatesAndValidatesTokenForEnabledUser() {
        JwtService jwtService = createJwtService(TEST_SECRET, 60_000L);
        UserDetails user = User.withUsername("alice@example.test")
                .password("encoded")
                .roles("CUSTOMER")
                .build();

        String token = jwtService.generateToken(user);

        assertEquals("alice@example.test", jwtService.extractUsername(token));
        assertTrue(jwtService.isTokenValid(token, user));
    }

    @Test
    void rejectsExpiredToken() {
        JwtService expiredJwtService = createJwtService(TEST_SECRET, -1_000L);
        UserDetails user = User.withUsername("alice@example.test")
                .password("encoded")
                .roles("CUSTOMER")
                .build();

        String expiredToken = expiredJwtService.generateToken(user);

        assertFalse(expiredJwtService.isTokenValid(expiredToken, user));
        assertThrows(JwtException.class,
                () -> expiredJwtService.extractUsername(expiredToken));
    }

    @Test
    void rejectsTokenSignedWithDifferentKey() {
        JwtService signer = createJwtService(OTHER_SECRET, 60_000L);
        JwtService verifier = createJwtService(TEST_SECRET, 60_000L);
        UserDetails user = User.withUsername("alice@example.test")
                .password("encoded")
                .roles("CUSTOMER")
                .build();

        String foreignToken = signer.generateToken(user);

        assertFalse(verifier.isTokenValid(foreignToken, user));
        assertThrows(JwtException.class,
                () -> verifier.extractUsername(foreignToken));
    }

    private JwtService createJwtService(String secret, long expirationMs) {
        JwtService service = new JwtService();
        ReflectionTestUtils.setField(service, "secretKey", secret);
        ReflectionTestUtils.setField(service, "jwtExpiration", expirationMs);
        return service;
    }
}
