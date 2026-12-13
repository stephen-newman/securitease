package com.example.store.repository;

import com.example.store.entity.Product;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ProductRepository extends JpaRepository<Product, Long> {

    // No @EntityGraph here: fetching the @ManyToMany "orders" collection on a paged
    // query triggers Hibernate HHH90003004 and in-memory pagination. Rely on batch
    // fetching (default_batch_fetch_size / @BatchSize) when mapping orderIds.
    Page<Product> findAll(Pageable pageable);

    @EntityGraph(attributePaths = {"orders"})
    Optional<Product> findById(Long id);
}
