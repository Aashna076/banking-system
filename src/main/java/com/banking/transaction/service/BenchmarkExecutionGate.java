
package com.banking.transaction.service;

import org.springframework.stereotype.Component;

import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.Supplier;

@Component
public class BenchmarkExecutionGate {

    private final ReentrantReadWriteLock lock =
            new ReentrantReadWriteLock(true);

    private volatile boolean benchmarkActive = false;

    // Execute a normal transaction only when benchmark is inactive
    public <T> T executeNormalTransaction(Supplier<T> operation) {

        lock.readLock().lock();

        try {
            if (benchmarkActive) {
                throw new IllegalStateException(
                        "Benchmark is in progress. Please retry later."
                );
            }

            return operation.get();

        } finally {
            lock.readLock().unlock();
        }
    }

    // Activate benchmark mode after existing normal transactions finish
    public void beginBenchmark() {

        lock.writeLock().lock();

        try {
            if (benchmarkActive) {
                throw new IllegalStateException(
                        "Another benchmark is already active."
                );
            }

            benchmarkActive = true;

        } finally {
            lock.writeLock().unlock();
        }
    }

    // Deactivate benchmark mode
    public void endBenchmark() {

        lock.writeLock().lock();

        try {
            benchmarkActive = false;

        } finally {
            lock.writeLock().unlock();
        }
    }

    public boolean isBenchmarkActive() {
        return benchmarkActive;
    }
}
