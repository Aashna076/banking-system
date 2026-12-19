
package com.banking.transaction.config;

import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/**
 * Configures stateless JWT authentication and strict URL role boundaries
 * separating public auth endpoints, CUSTOMER operations, ADMIN management/SQL
 * reports, and read-only ADMIN simulation history.
 */
@Configuration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class SecurityConfig {

    private static final Logger LOGGER =
            LoggerFactory.getLogger(SecurityConfig.class);

    private final JwtAuthenticationFilter jwtAuthenticationFilter;

    public SecurityConfig(
            JwtAuthenticationFilter jwtAuthenticationFilter) {
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http) throws Exception {

        http
            .cors(Customizer.withDefaults())

            // Stateless Bearer JWT API does not rely on browser cookies or form sessions.
            .csrf(csrf -> csrf.disable())

            .formLogin(form -> form.disable())

            .httpBasic(basic -> basic.disable())

            .sessionManagement(session -> session
                    .sessionCreationPolicy(SessionCreationPolicy.STATELESS))

            .exceptionHandling(exceptions -> exceptions
                    .authenticationEntryPoint(
                            new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED))
                    .accessDeniedHandler((request, response, accessDeniedException) -> {
                        Authentication auth =
                                SecurityContextHolder.getContext().getAuthentication();
                        LOGGER.warn(
                                "operation=ACCESS_CONTROL method={} uri={} roles={} "
                                        + "result=FORBIDDEN",
                                request.getMethod(),
                                request.getRequestURI(),
                                auth == null ? "NONE" : auth.getAuthorities());
                        response.sendError(
                                HttpServletResponse.SC_FORBIDDEN,
                                "Access denied.");
                    }))

            .authorizeHttpRequests(auth -> auth
                    .requestMatchers("/api/auth/**").permitAll()
                    // Admin dashboard, freeze/unfreeze, approvals, and SQL reports require ADMIN.
                    .requestMatchers("/api/admin/**").hasRole("ADMIN")
                    .requestMatchers("/api/customer/**").hasRole("CUSTOMER")
                    // Only read-only benchmark history remains exposed over HTTP for ADMIN users.
                    .requestMatchers("/api/simulation/**").hasRole("ADMIN")
                    .anyRequest().authenticated()
            )

            .addFilterBefore(
                    jwtAuthenticationFilter,
                    UsernamePasswordAuthenticationFilter.class
            );

        return http.build();
    }
}
