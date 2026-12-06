package com.banking.transaction.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.Digits;
import java.math.BigDecimal;

public record TransferRequest(
        @NotNull @Positive Long fromAccountId,
        @NotBlank @Size(max = 20) String toAccountNumber,
        @NotBlank @Size(max = 100) String idempotencyKey,
        @NotNull @Positive @Digits(integer = 13, fraction = 2)
        BigDecimal amount
) {}
