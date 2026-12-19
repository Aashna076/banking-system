
package com.banking.transaction.repository;

import com.banking.transaction.entity.Customer;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface CustomerRepository
        extends JpaRepository<Customer, Long> {

    boolean existsByEmail(String email);

    @Query("""
            SELECT c.customerId, c.firstName, c.lastName, c.email,
                   c.status, c.createdAt, COUNT(a)
            FROM Customer c
            LEFT JOIN Account a ON a.customer.customerId = c.customerId
            WHERE :query IS NULL
               OR (:customerIdSearch IS NOT NULL AND c.customerId = :customerIdSearch)
               OR LOWER(CONCAT(c.firstName, ' ', c.lastName)) LIKE CONCAT('%', :query, '%')
               OR LOWER(c.email) LIKE CONCAT('%', :query, '%')
            GROUP BY c.customerId, c.firstName, c.lastName, c.email,
                     c.status, c.createdAt
            ORDER BY c.customerId ASC
            """)
    List<Object[]> searchForReports(
            @Param("query") String query,
            @Param("customerIdSearch") Long customerIdSearch,
            Pageable pageable);
}

