package com.example.store.controller;

import com.example.store.dto.CreateOrderRequest;
import com.example.store.dto.OrderDTO;
import com.example.store.service.OrderService;

import lombok.RequiredArgsConstructor;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.Set;

@RestController
@RequestMapping({"/orders", "/order"})
@RequiredArgsConstructor
public class OrderController {

    private static final Set<String> ALLOWED_SORT_PROPERTIES = Set.of("id", "description");

    private final OrderService orderService;

    @GetMapping
    public Page<OrderDTO> getAllOrders(@RequestParam(required = false) String query, Pageable pageable) {
        validateSort(pageable);
        return orderService.getAllOrders(pageable);
    }

    @GetMapping("/{id}")
    public OrderDTO getOrder(@PathVariable Long id) {
        return orderService.getOrderById(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public OrderDTO createOrder(@RequestBody CreateOrderRequest request) {
        return orderService.createOrder(request);
    }

    private void validateSort(Pageable pageable) {
        pageable.getSort().forEach(order -> {
            String property = order.getProperty();
            if (!ALLOWED_SORT_PROPERTIES.contains(property)) {
                throw new IllegalArgumentException("Invalid sort property: " + property);
            }
        });
    }
}
