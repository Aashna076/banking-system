
package com.banking.transaction.controller;

import com.banking.transaction.entity.SimulationBenchmarkResult;
import com.banking.transaction.service.BenchmarkCoordinatorService;

import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/simulation/benchmarks")
public class TransactionSimulationController {

    private final BenchmarkCoordinatorService coordinatorService;

    public TransactionSimulationController(
            BenchmarkCoordinatorService coordinatorService) {
        this.coordinatorService = coordinatorService;
    }

    @GetMapping
    public List<SimulationBenchmarkResult> getAllBenchmarks() {
        return coordinatorService.getAllBenchmarks();
    }

    @GetMapping("/worker-count")
    public List<SimulationBenchmarkResult> getBenchmarksByWorkerCount(
            @RequestParam int workerThreads) {

        return coordinatorService.getBenchmarksByWorkerCount(workerThreads);
    }
}
