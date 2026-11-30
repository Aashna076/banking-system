
package com.banking.transaction.repository;

import com.banking.transaction.entity.SimulationBenchmarkResult;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SimulationBenchmarkResultRepository
        extends JpaRepository<SimulationBenchmarkResult, Long> {

    Optional<SimulationBenchmarkResult> findByRunId(String runId);

    List<SimulationBenchmarkResult> findAllByOrderByCreatedAtDesc();

    List<SimulationBenchmarkResult> findByWorkerThreadsOrderByCreatedAtDesc(
            int workerThreads
    );
}
