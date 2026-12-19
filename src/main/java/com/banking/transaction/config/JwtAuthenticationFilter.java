
package com.banking.transaction.config;

import com.banking.transaction.service.CustomUserDetailsService;
import com.banking.transaction.service.JwtService;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Validates incoming Bearer JWTs per HTTP request and establishes an MDC
 * {@code correlationId} so downstream security, service, and database logs
 * share a consistent request identifier without exposing tokens or secrets.
 */
@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final Logger LOGGER =
            LoggerFactory.getLogger(JwtAuthenticationFilter.class);
    private static final String CORRELATION_HEADER = "X-Correlation-ID";
    private static final String CORRELATION_MDC_KEY = "correlationId";
    private static final Pattern SAFE_CORRELATION_ID =
            Pattern.compile("^[A-Za-z0-9_-]{1,32}$");

    private final JwtService jwtService;
    private final CustomUserDetailsService userDetailsService;

    public JwtAuthenticationFilter(
            JwtService jwtService,
            CustomUserDetailsService userDetailsService) {

        this.jwtService = jwtService;
        this.userDetailsService = userDetailsService;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain)
            throws ServletException, IOException {

        String correlationId = resolveCorrelationId(
                request.getHeader(CORRELATION_HEADER));
        MDC.put(CORRELATION_MDC_KEY, correlationId);
        response.setHeader(CORRELATION_HEADER, correlationId);

        try {
            final String authorizationHeader =
                    request.getHeader("Authorization");

            if (authorizationHeader == null
                    || !authorizationHeader.startsWith("Bearer ")) {

                filterChain.doFilter(request, response);
                return;
            }

            final String jwtToken =
                    authorizationHeader.substring(7).trim();

            if (jwtToken.isEmpty()) {
                rejectUnauthorized(request, response, "empty_bearer_token");
                return;
            }

            try {
                String email = jwtService.extractUsername(jwtToken);

                if (email == null || email.isBlank()) {
                    rejectUnauthorized(request, response, "missing_subject");
                    return;
                }

                if (SecurityContextHolder.getContext()
                        .getAuthentication() == null) {

                    UserDetails userDetails =
                            userDetailsService.loadUserByUsername(email);

                    if (jwtService.isTokenValid(jwtToken, userDetails)) {

                        UsernamePasswordAuthenticationToken authentication =
                                new UsernamePasswordAuthenticationToken(
                                        userDetails,
                                        null,
                                        userDetails.getAuthorities()
                                );

                        authentication.setDetails(
                                new WebAuthenticationDetailsSource()
                                        .buildDetails(request)
                        );

                        SecurityContextHolder.getContext()
                                .setAuthentication(authentication);
                        LOGGER.debug(
                                "operation=JWT_AUTH method={} uri={} result=SUCCESS",
                                request.getMethod(),
                                request.getRequestURI());
                    } else {
                        rejectUnauthorized(
                                request, response, "invalid_or_expired_token");
                        return;
                    }
                }

            } catch (io.jsonwebtoken.JwtException
                     | IllegalArgumentException
                     | org.springframework.security.core.userdetails
                             .UsernameNotFoundException exception) {

                rejectUnauthorized(request, response, "token_verification_failed");
                return;
            }

            filterChain.doFilter(request, response);
        } finally {
            // Prevent correlation ID leakage across pooled servlet worker threads.
            MDC.remove(CORRELATION_MDC_KEY);
        }
    }

    private void rejectUnauthorized(
            HttpServletRequest request,
            HttpServletResponse response,
            String reason)
            throws IOException {
        LOGGER.warn(
                "operation=JWT_AUTH method={} uri={} result=REJECTED reason={}",
                request.getMethod(),
                request.getRequestURI(),
                reason);
        SecurityContextHolder.clearContext();
        response.sendError(
                HttpServletResponse.SC_UNAUTHORIZED,
                "Invalid or expired JWT token"
        );
    }

    private String resolveCorrelationId(String candidate) {
        if (candidate != null) {
            String trimmed = candidate.trim();
            if (SAFE_CORRELATION_ID.matcher(trimmed).matches()) {
                return trimmed;
            }
        }
        return UUID.randomUUID().toString().substring(0, 8);
    }
}
