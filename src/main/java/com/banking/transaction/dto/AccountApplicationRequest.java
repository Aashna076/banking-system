
package com.banking.transaction.dto;

import com.banking.transaction.entity.AccountType;
import jakarta.validation.constraints.NotNull;

public record AccountApplicationRequest(
        @NotNull AccountType accountType
) {}
