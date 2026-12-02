package com.banking.transaction.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RejectApplicationRequest(

        @NotBlank(message = "Rejection reason is required")
        @Size(max = 255, message = "Rejection reason cannot exceed 255 characters")
        String reason

) {}