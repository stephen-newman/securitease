package com.example.store.repository;

import com.example.store.entity.Order;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface OrderRepository extends JpaRepository<Order, Long> {

    // Only the @ManyToOne side is fetched here. Fetching the @ManyToMany "products"
    // collection via @EntityGraph would combine a collection fetch join with Pageable,
    // triggering Hibernate HHH90003004 and in-memory pagination. The collection is
    // loaded in batches via default_batch_fetch_size / @BatchSize instead.
    @EntityGraph(attributePaths = {"customer"})
    Page<Order> findAll(Pageable pageable);

    @EntityGraph(attributePaths = {"customer", "products"})
    Optional<Order> findById(Long id);
}
