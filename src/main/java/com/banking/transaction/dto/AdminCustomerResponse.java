package com.banking.transaction.dto;

import com.banking.transaction.entity.Customer;
import java.time.LocalDateTime;

public record AdminCustomerResponse(
        Long customerId,
        String firstName,
        String lastName,
        String fullName,
        String email,
        String phone,
        String status,
        LocalDateTime createdAt,
        long accountCount
) {
    public static AdminCustomerResponse from(Customer customer, long accountCount) {
        return new AdminCustomerResponse(
                customer.getCustomerId(),
                customer.getFirstName(),
                customer.getLastName(),
                customer.getFirstName() + " " + customer.getLastName(),
                customer.getEmail(),
                customer.getPhone(),
                customer.getStatus().name(),
                customer.getCreatedAt(),
                accountCount
        );
    }
}
