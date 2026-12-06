package com.banking.transaction.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Map;
import java.util.Properties;

public final class LocalEnvironmentBootstrap {

    private static final String JWT_SECRET_KEY = "JWT_SECRET";
    private static final String APP_JWT_SECRET_KEY = "app.jwt.secret";
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private LocalEnvironmentBootstrap() {
    }

    public static void initialize(Path envFile) {
        initialize(envFile, System.getenv(), System.getProperties());
    }

    static void initialize(
            Path envFile,
            Map<String, String> environment,
            Properties systemProperties) {

        String secret = firstNonBlank(
                systemProperties.getProperty(APP_JWT_SECRET_KEY),
                systemProperties.getProperty(JWT_SECRET_KEY),
                environment.get("APP_JWT_SECRET"),
                environment.get(JWT_SECRET_KEY),
                readJwtSecret(envFile)
        );

        if (secret == null) {
            secret = generateSecret();
        }

        validateSecret(secret);
        systemProperties.setProperty(APP_JWT_SECRET_KEY, secret);
    }

    private static String generateSecret() {
        byte[] bytes = new byte[32];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getEncoder().encodeToString(bytes);
    }

    private static String readJwtSecret(Path envFile) {
        if (!Files.exists(envFile)) {
            return null;
        }

        try {
            for (String line : Files.readAllLines(envFile, StandardCharsets.UTF_8)) {
                String trimmed = line.trim();
                if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                    continue;
                }

                int separator = trimmed.indexOf('=');
                if (separator < 0
                        || !trimmed.substring(0, separator).trim()
                                .equals(JWT_SECRET_KEY)) {
                    continue;
                }

                String value = trimmed.substring(separator + 1).trim();
                if (value.length() >= 2
                        && ((value.startsWith("\"") && value.endsWith("\""))
                        || (value.startsWith("'") && value.endsWith("'")))) {
                    value = value.substring(1, value.length() - 1);
                }
                return nonBlank(value);
            }
            return null;
        } catch (IOException exception) {
            throw new IllegalStateException(
                    "Could not read the root .env file.", exception);
        }
    }

    private static void validateSecret(String secret) {
        try {
            if (Base64.getDecoder().decode(secret).length < 32) {
                throw new IllegalStateException(
                        "JWT_SECRET must be Base64-encoded and contain at least "
                                + "32 bytes.");
            }
        } catch (IllegalArgumentException exception) {
            throw new IllegalStateException(
                    "JWT_SECRET must be a valid Base64-encoded secret of at "
                            + "least 32 bytes.",
                    exception);
        }
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            String normalized = nonBlank(value);
            if (normalized != null) {
                return normalized;
            }
        }
        return null;
    }

    private static String nonBlank(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}
