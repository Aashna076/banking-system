
package com.banking.transaction.controller;

import com.banking.transaction.dto.TransactionSimulationResult;
import com.banking.transaction.entity.SimulationBenchmarkResult;
import com.banking.transaction.service.BenchmarkCoordinatorService;

import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/simulation")
public class TransactionSimulationController {

    private final BenchmarkCoordinatorService coordinatorService;

    public TransactionSimulationController(
            BenchmarkCoordinatorService coordinatorService) {
        this.coordinatorService = coordinatorService;
    }

    @PostMapping("/run")
    public TransactionSimulationResult runSimulation(
            @RequestParam(defaultValue = "100") int totalTransactions,
            @RequestParam(defaultValue = "5") int workerThreads) {

        return coordinatorService.runBenchmark(
                totalTransactions,
                workerThreads
        );
    }

    @GetMapping("/benchmarks")
    public List<SimulationBenchmarkResult> getAllBenchmarks() {
        return coordinatorService.getAllBenchmarks();
    }

    @GetMapping("/benchmarks/worker-count")
    public List<SimulationBenchmarkResult> getBenchmarksByWorkerCount(
            @RequestParam int workerThreads) {

        return coordinatorService.getBenchmarksByWorkerCount(workerThreads);
    }
}
