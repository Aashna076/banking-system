package com.banking.transaction.config;

import com.banking.transaction.service.CustomUserDetailsService;
import com.banking.transaction.service.JwtService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class JwtAuthenticationFilterTest {

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void rejectsTokenThatFailsCurrentUserValidationAsUnauthorized()
            throws Exception {
        JwtService jwtService = mock(JwtService.class);
        CustomUserDetailsService userDetailsService =
                mock(CustomUserDetailsService.class);
        UserDetails userDetails = User.withUsername("admin@example.test")
                .password("irrelevant")
                .roles("ADMIN")
                .build();

        when(jwtService.extractUsername("test-token"))
                .thenReturn("admin@example.test");
        when(userDetailsService.loadUserByUsername("admin@example.test"))
                .thenReturn(userDetails);
        when(jwtService.isTokenValid("test-token", userDetails))
                .thenReturn(false);

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRequestURI("/api/admin/dashboard");
        request.addHeader("Authorization", "Bearer test-token");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        new JwtAuthenticationFilter(jwtService, userDetailsService)
                .doFilter(request, response, chain);

        assertEquals(401, response.getStatus());
        assertNull(chain.getRequest());
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    @Test
    void rejectsBlankBearerTokenAsUnauthorized() throws Exception {
        JwtService jwtService = mock(JwtService.class);
        CustomUserDetailsService userDetailsService =
                mock(CustomUserDetailsService.class);

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRequestURI("/api/customer/dashboard");
        request.addHeader("Authorization", "Bearer   ");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        new JwtAuthenticationFilter(jwtService, userDetailsService)
                .doFilter(request, response, chain);

        assertEquals(401, response.getStatus());
        assertNull(chain.getRequest());
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    @Test
    void rejectsIllegalArgumentFromJwtParserAsUnauthorized() throws Exception {
        JwtService jwtService = mock(JwtService.class);
        CustomUserDetailsService userDetailsService =
                mock(CustomUserDetailsService.class);
        when(jwtService.extractUsername("malformed"))
                .thenThrow(new IllegalArgumentException("Malformed token"));

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRequestURI("/api/customer/dashboard");
        request.addHeader("Authorization", "Bearer malformed");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        new JwtAuthenticationFilter(jwtService, userDetailsService)
                .doFilter(request, response, chain);

        assertEquals(401, response.getStatus());
        assertNull(chain.getRequest());
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }
}
