package com.banking.transaction.service;

import com.banking.transaction.entity.User;
import com.banking.transaction.entity.UserRole;
import com.banking.transaction.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CustomUserDetailsServiceTest {

    @Test
    void mapsAdminRoleToSpringAdminAuthority() {
        UserRepository userRepository = mock(UserRepository.class);
        User admin = new User();
        admin.setEmail("admin@example.test");
        admin.setPassword("encoded-password");
        admin.setRole(UserRole.ADMIN);

        when(userRepository.findByEmail("admin@example.test"))
                .thenReturn(Optional.of(admin));

        UserDetails userDetails =
                new CustomUserDetailsService(userRepository)
                        .loadUserByUsername("admin@example.test");

        assertTrue(userDetails.getAuthorities().contains(
                new SimpleGrantedAuthority("ROLE_ADMIN")));
    }
}
