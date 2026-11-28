
package com.banking.transaction.controller;

import com.banking.transaction.dto.TransactionSimulationResult;
import com.banking.transaction.service.TransactionSimulatorService;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/simulation")
public class TransactionSimulationController {

    private final TransactionSimulatorService simulatorService;

    public TransactionSimulationController(
            TransactionSimulatorService simulatorService) {
        this.simulatorService = simulatorService;
    }

    @PostMapping("/run")
    public TransactionSimulationResult runSimulation(
            @RequestParam(defaultValue = "100") int totalTransactions,
            @RequestParam(defaultValue = "5") int workerThreads) {

        return simulatorService.simulateTransactions(
                totalTransactions,
                workerThreads
        );
    }
}
