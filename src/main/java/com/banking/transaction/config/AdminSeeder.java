
package com.banking.transaction.config;

import com.banking.transaction.entity.User;
import com.banking.transaction.entity.UserRole;
import com.banking.transaction.repository.UserRepository;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.password.PasswordEncoder;

@Configuration
@ConditionalOnProperty(
        name = "app.benchmark.run",
        havingValue = "false",
        matchIfMissing = true)
public class AdminSeeder {

    @Value("${app.admin.email:}")
    private String adminEmail;

    @Value("${app.admin.password:}")
    private String adminPassword;

    @Bean
    public CommandLineRunner createAdmin(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder) {

        return args -> {

            if (adminEmail == null || adminEmail.isBlank()
                    || adminPassword == null || adminPassword.isBlank()) {
                System.out.println("Admin credentials not configured. Skipping admin creation.");
                return;
            }

            String normalizedEmail = adminEmail.trim().toLowerCase();

            if (userRepository.existsByEmail(normalizedEmail)) {
                System.out.println("Admin/user already exists. Skipping admin creation.");
                return;
            }

            User admin = new User();
            admin.setEmail(normalizedEmail);
            admin.setPassword(passwordEncoder.encode(adminPassword));
            admin.setRole(UserRole.ADMIN);
            admin.setCustomer(null);
            admin.setEnabled(true);

            userRepository.save(admin);

            System.out.println("Admin account created successfully.");
        };
    }
}
