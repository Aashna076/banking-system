
package com.banking.transaction.controller;

import com.banking.transaction.dto.TransactionSimulationResult;
import com.banking.transaction.entity.SimulationBenchmarkResult;
import com.banking.transaction.service.TransactionSimulatorService;
import com.banking.transaction.service.SimulationBenchmarkService;

import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/simulation")
public class TransactionSimulationController {

    private final TransactionSimulatorService simulatorService;
    private final SimulationBenchmarkService benchmarkService;

    public TransactionSimulationController(
            TransactionSimulatorService simulatorService,
            SimulationBenchmarkService benchmarkService) {
        this.simulatorService = simulatorService;
        this.benchmarkService = benchmarkService;
    }

    @PostMapping("/run")
    public TransactionSimulationResult runSimulation(
            @RequestParam(defaultValue = "100") int totalTransactions,
            @RequestParam(defaultValue = "5") int workerThreads) {

        TransactionSimulationResult result =
                simulatorService.simulateTransactions(
                        totalTransactions,
                        workerThreads
                );

        benchmarkService.saveBenchmark(result);

        return result;
    }

    @GetMapping("/benchmarks")
    public List<SimulationBenchmarkResult> getAllBenchmarks() {
        return benchmarkService.getAllBenchmarks();
    }

    @GetMapping("/benchmarks/worker-count")
    public List<SimulationBenchmarkResult> getBenchmarksByWorkerCount(
            @RequestParam int workerThreads) {

        return benchmarkService.getBenchmarksByWorkerCount(workerThreads);
    }
}
