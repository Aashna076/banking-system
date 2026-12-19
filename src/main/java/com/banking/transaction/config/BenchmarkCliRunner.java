package com.banking.transaction.config;

import com.banking.transaction.dto.TransactionSimulationResult;
import com.banking.transaction.service.BenchmarkCoordinatorService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.io.PrintStream;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Backend-terminal-only runner for executing 50,000+ simulated transactions against
 * {@code banking_system_benchmark}. Enabled only when {@code --app.benchmark.run=true}
 * so the web portal and browser clients never trigger benchmark workloads.
 */
@Component
@ConditionalOnProperty(name = "app.benchmark.run", havingValue = "true")
public class BenchmarkCliRunner implements ApplicationRunner {

    static final int DEFAULT_TRANSACTIONS = 50_000;
    static final int DEFAULT_WORKERS = 10;

    private final BenchmarkCoordinatorService coordinatorService;
    private final Environment environment;
    private final ConfigurableApplicationContext applicationContext;
    private final PrintStream out;

    @Autowired
    public BenchmarkCliRunner(
            BenchmarkCoordinatorService coordinatorService,
            Environment environment,
            ConfigurableApplicationContext applicationContext) {
        this(coordinatorService, environment, applicationContext, System.out);
    }

    BenchmarkCliRunner(
            BenchmarkCoordinatorService coordinatorService,
            Environment environment,
            ConfigurableApplicationContext applicationContext,
            PrintStream out) {
        this.coordinatorService = coordinatorService;
        this.environment = environment;
        this.applicationContext = applicationContext;
        this.out = out;
    }

    @Override
    public void run(ApplicationArguments args) {
        int exitCode = execute(args);
        int closedCode = SpringApplication.exit(
                applicationContext, () -> exitCode);
        if (closedCode != 0) {
            System.exit(closedCode);
        }
    }

    public int execute(ApplicationArguments args) {
        int totalTransactions;
        int workerThreads;
        try {
            totalTransactions = resolvePositiveInt(
                    args,
                    "transactions",
                    "app.benchmark.transactions",
                    DEFAULT_TRANSACTIONS,
                    "Total transactions");
            workerThreads = resolvePositiveInt(
                    args,
                    "workers",
                    "app.benchmark.workers",
                    DEFAULT_WORKERS,
                    "Worker threads");
            if (workerThreads < 1 || workerThreads > 20) {
                throw new IllegalArgumentException(
                        "Worker threads must be between 1 and 20");
            }
        } catch (IllegalArgumentException exception) {
            out.println("[Benchmark Error] " + exception.getMessage());
            return 1;
        }

        out.println("========================================");
        out.println("Banking System Backend-Only Benchmark");
        out.println("Target Database : "
                + DatabaseRoutingDataSource.BENCHMARK_DATABASE);
        out.println("Transactions    : " + totalTransactions);
        out.println("Worker Threads  : " + workerThreads);
        out.println("========================================");

        AtomicInteger lastReportedPercent = new AtomicInteger(-1);

        try {
            TransactionSimulationResult result = coordinatorService.runBenchmark(
                    totalTransactions,
                    workerThreads,
                    (completed, total, succeeded, failed) -> {
                        int percent = (int) ((completed * 100L) / total);
                        if (completed == total
                                || percent >= lastReportedPercent.get() + 10) {
                            lastReportedPercent.set(percent);
                            out.printf(
                                    Locale.ROOT,
                                    "[Benchmark Progress] %d / %d (%d%%) | "
                                            + "Success: %d | Failed: %d%n",
                                    completed,
                                    total,
                                    percent,
                                    succeeded,
                                    failed);
                        }
                    });

            long sumCounts = result.getSuccessfulTransactions()
                    + result.getFailedTransactions();
            if (sumCounts != result.getTotalTransactions()) {
                throw new IllegalStateException(
                        "Transaction count mismatch: successful ("
                                + result.getSuccessfulTransactions()
                                + ") + failed ("
                                + result.getFailedTransactions()
                                + ") != total ("
                                + result.getTotalTransactions() + ")");
            }

            double executionSeconds = result.getTotalTimeMillis() / 1000.0;
            out.println("========================================");
            out.println("Benchmark Completed");
            out.println("Run ID                  : " + result.getRunId());
            out.println("Workload Seed           : "
                    + result.getWorkloadSeed());
            out.println("Total Transactions      : "
                    + result.getTotalTransactions());
            out.println("Worker Threads          : "
                    + result.getWorkerThreads());
            out.println("Successful Transactions : "
                    + result.getSuccessfulTransactions());
            out.println("Failed Transactions     : "
                    + result.getFailedTransactions());
            out.println("Count Verification      : "
                    + result.getSuccessfulTransactions() + " + "
                    + result.getFailedTransactions() + " = "
                    + result.getTotalTransactions() + " (VERIFIED)");
            out.printf(
                    Locale.ROOT,
                    "Execution Time          : %d ms (%.2f s)%n",
                    result.getTotalTimeMillis(),
                    executionSeconds);
            out.printf(
                    Locale.ROOT,
                    "Transactions Per Second : %.2f TPS%n",
                    result.getTransactionsPerSecond());
            out.println("========================================");
            return 0;
        } catch (RuntimeException exception) {
            out.println("[Benchmark Failed] " + exception.getMessage());
            return 1;
        }
    }

    private int resolvePositiveInt(
            ApplicationArguments args,
            String shortOption,
            String propertyName,
            int defaultValue,
            String label) {
        String rawValue = firstOptionValue(args, shortOption);
        if (rawValue == null) {
            rawValue = firstOptionValue(args, propertyName);
        }
        if (rawValue == null) {
            rawValue = environment.getProperty(propertyName);
        }
        if (rawValue == null || rawValue.isBlank()) {
            return defaultValue;
        }
        try {
            int parsed = Integer.parseInt(rawValue.trim());
            if (parsed <= 0) {
                throw new IllegalArgumentException(
                        label + " must be greater than zero");
            }
            return parsed;
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException(
                    label + " must be a valid integer: " + rawValue,
                    exception);
        }
    }

    private static String firstOptionValue(
            ApplicationArguments args,
            String optionName) {
        if (args == null || !args.containsOption(optionName)) {
            return null;
        }
        List<String> values = args.getOptionValues(optionName);
        if (values == null || values.isEmpty()) {
            return null;
        }
        return values.get(0);
    }
}
