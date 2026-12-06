package com.banking.transaction.config;

import com.zaxxer.hikari.HikariDataSource;
import org.springframework.boot.jdbc.autoconfigure.DataSourceProperties;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Primary;
import org.springframework.core.env.Environment;

import javax.sql.DataSource;

@Configuration
@EnableConfigurationProperties(DataSourceProperties.class)
public class DatabaseRoutingConfiguration {

    @Bean(destroyMethod = "close")
    @Primary
    public DatabaseRoutingDataSource dataSource(
            DataSourceProperties primaryProperties,
            Environment environment) {

        String benchmarkUrl = environment.getProperty(
                "app.benchmark.datasource.url");
        String benchmarkUsername = environment.getProperty(
                "app.benchmark.datasource.username", "");
        String benchmarkPassword = environment.getProperty(
                "app.benchmark.datasource.password", "");

        if (benchmarkUrl != null && !benchmarkUrl.isBlank()) {
            DatabaseNameValidator.requireDatabase(
                    benchmarkUrl,
                    DatabaseRoutingDataSource.BENCHMARK_DATABASE,
                    "Benchmark datasource");
            if (benchmarkUsername.isBlank() || benchmarkPassword.isBlank()) {
                throw new IllegalStateException(
                        "Set DB_BENCHMARK_USERNAME and "
                                + "DB_BENCHMARK_PASSWORD explicitly when "
                                + "DB_BENCHMARK_URL is configured. Primary "
                                + "database credentials are never reused.");
            }
        }

        HikariDataSource primaryDataSource = primaryProperties
                .initializeDataSourceBuilder()
                .type(HikariDataSource.class)
                .build();
        Binder.get(environment).bind(
                "spring.datasource.hikari",
                Bindable.ofInstance(primaryDataSource));

        DataSource benchmarkDataSource = null;

        if (benchmarkUrl != null && !benchmarkUrl.isBlank()) {
            HikariDataSource benchmarkPool = new HikariDataSource();
            benchmarkPool.setJdbcUrl(benchmarkUrl);
            benchmarkPool.setUsername(benchmarkUsername);
            benchmarkPool.setPassword(benchmarkPassword);
            benchmarkPool.setDriverClassName(environment.getProperty(
                    "app.benchmark.datasource.driver-class-name",
                    "com.mysql.cj.jdbc.Driver"));
            benchmarkPool.setPoolName("banking-benchmark-pool");
            Binder.get(environment).bind(
                    "app.benchmark.datasource.hikari",
                    Bindable.ofInstance(benchmarkPool));
            benchmarkDataSource = benchmarkPool;
        }

        return new DatabaseRoutingDataSource(
                primaryDataSource,
                benchmarkDataSource);
    }
}
