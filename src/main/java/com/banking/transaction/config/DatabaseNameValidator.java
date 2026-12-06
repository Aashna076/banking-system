package com.banking.transaction.config;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class DatabaseNameValidator {

    private static final Pattern MYSQL_JDBC_URL = Pattern.compile(
            "^jdbc:mysql://[^/]+/([^/?;]+)(?:[?;].*)?$",
            Pattern.CASE_INSENSITIVE);

    private DatabaseNameValidator() {
    }

    public static void requireDatabase(
            String jdbcUrl,
            String expectedDatabase,
            String datasourceName) {

        Matcher matcher = jdbcUrl == null
                ? null
                : MYSQL_JDBC_URL.matcher(jdbcUrl.trim());

        if (matcher == null || !matcher.matches()) {
            throw new IllegalStateException(
                    datasourceName + " must use a MySQL JDBC URL for database '"
                            + expectedDatabase + "'.");
        }

        String actualDatabase = matcher.group(1);
        if (!expectedDatabase.equals(actualDatabase)) {
            throw new IllegalStateException(
                    datasourceName + " must target database '"
                            + expectedDatabase + "', not '"
                            + actualDatabase + "'.");
        }
    }
}
