package com.banking.transaction.config;

import com.banking.transaction.dto.TransactionSimulationResult;
import com.banking.transaction.service.BenchmarkCoordinatorService;
import com.banking.transaction.service.TransactionSimulatorService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.mock.env.MockEnvironment;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class BenchmarkCliRunnerTest {

    private BenchmarkCoordinatorService coordinatorService;
    private MockEnvironment environment;
    private ConfigurableApplicationContext applicationContext;
    private ByteArrayOutputStream outputBuffer;
    private BenchmarkCliRunner runner;

    @BeforeEach
    void setUp() {
        coordinatorService = mock(BenchmarkCoordinatorService.class);
        environment = new MockEnvironment();
        applicationContext = mock(ConfigurableApplicationContext.class);
        outputBuffer = new ByteArrayOutputStream();
        runner = new BenchmarkCliRunner(
                coordinatorService,
                environment,
                applicationContext,
                new PrintStream(outputBuffer, true, StandardCharsets.UTF_8));
    }

    @Test
    void executesDefault50kBenchmarkAndPrintsProgressAndSummary() {
        when(coordinatorService.runBenchmark(
                eq(50_000),
                eq(10),
                any(TransactionSimulatorService.ProgressListener.class)))
                .thenAnswer(invocation -> {
                    TransactionSimulatorService.ProgressListener listener =
                            invocation.getArgument(2);
                    listener.onBatchCompleted(5_000, 50_000, 4_950, 50);
                    listener.onBatchCompleted(50_000, 50_000, 49_500, 500);
                    return new TransactionSimulationResult(
                            "run-50k",
                            20261130L,
                            50_000,
                            10,
                            49_500,
                            500,
                            12_500L,
                            4_000.00);
                });

        int exitCode = runner.execute(new DefaultApplicationArguments());

        assertEquals(0, exitCode);
        String output = outputBuffer.toString(StandardCharsets.UTF_8);
        assertTrue(output.contains("Target Database : banking_system_benchmark"));
        assertTrue(output.contains("[Benchmark Progress] 5000 / 50000 (10%)"));
        assertTrue(output.contains("[Benchmark Progress] 50000 / 50000 (100%)"));
        assertTrue(output.contains("Total Transactions      : 50000"));
        assertTrue(output.contains("Successful Transactions : 49500"));
        assertTrue(output.contains("Failed Transactions     : 500"));
        assertTrue(output.contains("Count Verification      : 49500 + 500 = 50000 (VERIFIED)"));
        assertTrue(output.contains("Execution Time          : 12500 ms (12.50 s)"));
        assertTrue(output.contains("Transactions Per Second : 4000.00 TPS"));
    }

    @Test
    void acceptsConfiguredTransactionsAndWorkersFromArgumentsAndEnvironment() {
        when(coordinatorService.runBenchmark(
                eq(1_000),
                eq(5),
                any(TransactionSimulatorService.ProgressListener.class)))
                .thenReturn(new TransactionSimulationResult(
                        "run-1k", 20261130L, 1_000, 5, 990, 10, 500L, 2_000.0));

        int cliExit = runner.execute(new DefaultApplicationArguments(
                "--transactions=1000", "--workers=5"));
        assertEquals(0, cliExit);

        environment.setProperty("app.benchmark.transactions", "2500");
        environment.setProperty("app.benchmark.workers", "20");
        when(coordinatorService.runBenchmark(
                eq(2_500),
                eq(20),
                any(TransactionSimulatorService.ProgressListener.class)))
                .thenReturn(new TransactionSimulationResult(
                        "run-2500", 20261130L, 2_500, 20, 2_490, 10, 1_000L, 2_500.0));

        int envExit = runner.execute(new DefaultApplicationArguments());
        assertEquals(0, envExit);
    }

    @Test
    void rejectsInvalidCountsAndHandlesCoordinatorFailures() {
        int badWorkersExit = runner.execute(new DefaultApplicationArguments(
                "--transactions=100", "--workers=25"));
        assertEquals(1, badWorkersExit);
        verifyNoInteractions(coordinatorService);

        when(coordinatorService.runBenchmark(
                eq(100),
                eq(5),
                any(TransactionSimulatorService.ProgressListener.class)))
                .thenThrow(new IllegalStateException(
                        "Benchmark database is not configured"));

        int failedRunExit = runner.execute(new DefaultApplicationArguments(
                "--transactions=100", "--workers=5"));
        assertEquals(1, failedRunExit);
        String output = outputBuffer.toString(StandardCharsets.UTF_8);
        assertTrue(output.contains("[Benchmark Failed] Benchmark database is not configured"));
    }
}
