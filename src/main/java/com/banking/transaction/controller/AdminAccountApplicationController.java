package com.banking.transaction.controller;
import com.banking.transaction.dto.AccountApplicationResponse;
import com.banking.transaction.dto.RejectApplicationRequest;
import com.banking.transaction.entity.AccountApplication;
import com.banking.transaction.service.AccountApplicationService;

import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/admin/applications")
public class AdminAccountApplicationController {

    private final AccountApplicationService applicationService;

    public AdminAccountApplicationController(
            AccountApplicationService applicationService) {
        this.applicationService = applicationService;
    }

    @GetMapping("/pending")
    public ResponseEntity<List<AccountApplicationResponse>>
    getPendingApplications() {

        List<AccountApplicationResponse> applications =
                applicationService.getPendingApplications()
                        .stream()
                        .map(AccountApplicationResponse::from)
                        .toList();

        return ResponseEntity.ok(applications);
    }

    @PatchMapping("/{applicationId}/approve")
    public ResponseEntity<AccountApplicationResponse> approveApplication(
            @PathVariable Long applicationId) {

        AccountApplication application =
                applicationService.approveApplication(applicationId);

        return ResponseEntity.ok(
                AccountApplicationResponse.from(application));
    }

    @PatchMapping("/{applicationId}/reject")
    public ResponseEntity<AccountApplicationResponse> rejectApplication(
            @PathVariable Long applicationId,
            @Valid @RequestBody RejectApplicationRequest request) {

        AccountApplication application =
                applicationService.rejectApplication(
                        applicationId, request.reason());

        return ResponseEntity.ok(
                AccountApplicationResponse.from(application));
}
}
