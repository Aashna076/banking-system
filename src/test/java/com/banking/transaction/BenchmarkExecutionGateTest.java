
package com.banking.transaction;

import com.banking.transaction.service.BenchmarkExecutionGate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

class BenchmarkExecutionGateTest {

    private BenchmarkExecutionGate gate;

    @BeforeEach
    void setUp() {
        gate = new BenchmarkExecutionGate();
    }

    @Test
    void shouldRejectNormalTransactionsDuringBenchmark() {
        gate.beginBenchmark();

        try {
            assertThrows(
                    IllegalStateException.class,
                    () -> gate.executeNormalTransaction(() -> "SUCCESS")
            );

            assertTrue(gate.isBenchmarkActive());
        } finally {
            gate.endBenchmark();
        }

        assertFalse(gate.isBenchmarkActive());
    }

    @Test
    void shouldAllowNormalTransactionsAfterBenchmarkEnds() {
        gate.beginBenchmark();
        gate.endBenchmark();

        String result = gate.executeNormalTransaction(() -> "SUCCESS");

        assertEquals("SUCCESS", result);
    }

    @Test
    void shouldWaitForRunningNormalTransactionBeforeStartingBenchmark()
            throws Exception {

        ExecutorService executor = Executors.newFixedThreadPool(2);

        CountDownLatch transactionStarted = new CountDownLatch(1);
        CountDownLatch releaseTransaction = new CountDownLatch(1);
        AtomicBoolean benchmarkStarted = new AtomicBoolean(false);

        try {
            Future<?> normalTransaction = executor.submit(() ->
                    gate.executeNormalTransaction(() -> {
                        transactionStarted.countDown();

                        try {
                            if (!releaseTransaction.await(5, TimeUnit.SECONDS)) {
                                throw new IllegalStateException(
                                        "Timed out waiting to release transaction"
                                );
                            }
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            throw new RuntimeException(e);
                        }

                        return "SUCCESS";
                    })
            );

            assertTrue(transactionStarted.await(2, TimeUnit.SECONDS));

            Future<?> benchmarkStart = executor.submit(() -> {
                gate.beginBenchmark();
                benchmarkStarted.set(true);
            });

            try {
                Thread.sleep(200);

                assertFalse(
                        benchmarkStarted.get(),
                        "Benchmark should wait for the running transaction"
                );
            } finally {
                releaseTransaction.countDown();
            }

            normalTransaction.get(2, TimeUnit.SECONDS);
            benchmarkStart.get(2, TimeUnit.SECONDS);

            assertTrue(benchmarkStarted.get());
            assertTrue(gate.isBenchmarkActive());

        } finally {
            releaseTransaction.countDown();

            if (gate.isBenchmarkActive()) {
                gate.endBenchmark();
            }

            executor.shutdownNow();
        }
    }
}
