package com.example.store.repository;

import com.example.store.entity.Customer;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CustomerRepository extends JpaRepository<Customer, Long> {

    Page<Customer> findAll(Pageable pageable);

    @Query(value = "SELECT * FROM customer WHERE name ILIKE :pattern ESCAPE '\\'", nativeQuery = true)
    Page<Customer> findByNameIlike(@Param("pattern") String pattern, Pageable pageable);
}
