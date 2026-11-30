
package com.banking.transaction;

import com.banking.transaction.dto.TransactionSimulationResult;
import com.banking.transaction.entity.SimulationBenchmarkResult;
import com.banking.transaction.repository.SimulationBenchmarkResultRepository;
import com.banking.transaction.service.SimulationBenchmarkService;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SimulationBenchmarkServiceTest {

    @Mock
    private SimulationBenchmarkResultRepository benchmarkRepository;

    @InjectMocks
    private SimulationBenchmarkService benchmarkService;

    private TransactionSimulationResult createValidResult() {
        return new TransactionSimulationResult(
                "test-run-001",
                20261130L,
                100,
                5,
                95,
                5,
                1500,
                66.67
        );
    }

    @Test
    void shouldSaveBenchmarkResultSuccessfully() {

        TransactionSimulationResult result = createValidResult();

        when(benchmarkRepository.findByRunId("test-run-001"))
                .thenReturn(Optional.empty());

        when(benchmarkRepository.save(any(SimulationBenchmarkResult.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        SimulationBenchmarkResult saved =
                benchmarkService.saveBenchmark(result);

        assertEquals("test-run-001", saved.getRunId());
        assertEquals(20261130L, saved.getWorkloadSeed());
        assertEquals(100, saved.getTotalTransactions());
        assertEquals(5, saved.getWorkerThreads());
        assertEquals(95, saved.getSuccessfulTransactions());
        assertEquals(5, saved.getFailedTransactions());
        assertEquals(1500, saved.getTotalTimeMillis());
        assertEquals(66.67, saved.getTransactionsPerSecond(), 0.01);

        verify(benchmarkRepository).save(any(SimulationBenchmarkResult.class));
    }

    @Test
    void shouldRejectNullSimulationResult() {

        assertThrows(
                IllegalArgumentException.class,
                () -> benchmarkService.saveBenchmark(null)
        );

        verifyNoInteractions(benchmarkRepository);
    }

    @Test
    void shouldRejectDuplicateRunId() {

        TransactionSimulationResult result = createValidResult();

        when(benchmarkRepository.findByRunId("test-run-001"))
                .thenReturn(Optional.of(new SimulationBenchmarkResult()));

        assertThrows(
                IllegalArgumentException.class,
                () -> benchmarkService.saveBenchmark(result)
        );

        verify(benchmarkRepository, never())
                .save(any(SimulationBenchmarkResult.class));
    }

    @Test
    void shouldRejectMismatchedTransactionCounts() {

        TransactionSimulationResult result =
                new TransactionSimulationResult(
                        "test-run-002",
                        20261130L,
                        100,
                        5,
                        90,
                        5,
                        1500,
                        63.33
                );

        assertThrows(
                IllegalArgumentException.class,
                () -> benchmarkService.saveBenchmark(result)
        );

        verifyNoInteractions(benchmarkRepository);
    }

    @Test
    void shouldRetrieveAllBenchmarkResults() {

        List<SimulationBenchmarkResult> expected =
                List.of(new SimulationBenchmarkResult());

        when(benchmarkRepository.findAllByOrderByCreatedAtDesc())
                .thenReturn(expected);

        List<SimulationBenchmarkResult> actual =
                benchmarkService.getAllBenchmarks();

        assertEquals(expected, actual);

        verify(benchmarkRepository)
                .findAllByOrderByCreatedAtDesc();
    }

    @Test
    void shouldRetrieveBenchmarksByWorkerCount() {

        List<SimulationBenchmarkResult> expected =
                List.of(new SimulationBenchmarkResult());

        when(benchmarkRepository
                .findByWorkerThreadsOrderByCreatedAtDesc(5))
                .thenReturn(expected);

        List<SimulationBenchmarkResult> actual =
                benchmarkService.getBenchmarksByWorkerCount(5);

        assertEquals(expected, actual);

        verify(benchmarkRepository)
                .findByWorkerThreadsOrderByCreatedAtDesc(5);
    }

    @Test
    void shouldRejectInvalidWorkerCount() {

        assertThrows(
                IllegalArgumentException.class,
                () -> benchmarkService.getBenchmarksByWorkerCount(25)
        );

        verifyNoInteractions(benchmarkRepository);
    }
}
