package com.banking.transaction.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Map;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class LocalEnvironmentBootstrapTest {

    @TempDir
    Path temporaryDirectory;

    @Test
    void generatesSecretInMemoryWithoutChangingLocalEnvironmentFile()
            throws Exception {
        Path envFile = temporaryDirectory.resolve(".env");
        String originalContent = "DB_PASSWORD=\nJWT_SECRET=\nAPP_ADMIN_EMAIL=\n";
        Files.writeString(envFile, originalContent, StandardCharsets.UTF_8);
        Properties properties = new Properties();

        LocalEnvironmentBootstrap.initialize(envFile, Map.of(), properties);
        String generated = properties.getProperty("app.jwt.secret");

        assertNotNull(generated);
        assertEquals(32, Base64.getDecoder().decode(generated).length);
        assertEquals(
                originalContent,
                Files.readString(envFile, StandardCharsets.UTF_8));

        LocalEnvironmentBootstrap.initialize(envFile, Map.of(), properties);
        assertEquals(generated, properties.getProperty("app.jwt.secret"));
    }

    @Test
    void preservesExistingSecretAndPrefersOperatingSystemValue()
            throws Exception {
        String fileSecret = Base64.getEncoder()
                .encodeToString(new byte[32]);
        Path envFile = temporaryDirectory.resolve(".env");
        Files.writeString(envFile, "JWT_SECRET=" + fileSecret);
        Properties properties = new Properties();
        byte[] environmentKey = new byte[32];
        environmentKey[0] = 1;
        String environmentSecret = Base64.getEncoder()
                .encodeToString(environmentKey);

        LocalEnvironmentBootstrap.initialize(
                envFile,
                Map.of("JWT_SECRET", environmentSecret),
                properties);

        assertEquals(
                "JWT_SECRET=" + fileSecret,
                Files.readString(envFile, StandardCharsets.UTF_8));
        assertEquals(environmentSecret, properties.getProperty("app.jwt.secret"));
    }

    @Test
    void generatesInMemorySecretWhenNoLocalEnvFileExists() {
        Properties properties = new Properties();
        Path missingEnvFile = temporaryDirectory.resolve(".env");

        LocalEnvironmentBootstrap.initialize(
                missingEnvFile,
                Map.of(),
                properties);

        assertNotNull(properties.getProperty("app.jwt.secret"));
        assertEquals(
                32,
                Base64.getDecoder().decode(
                        properties.getProperty("app.jwt.secret")).length);
        assertFalse(Files.exists(missingEnvFile));
        assertNull(properties.getProperty("JWT_SECRET"));
    }
}
