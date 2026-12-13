package com.example.store.controller;

import com.example.store.dto.CreateCustomerRequest;
import com.example.store.dto.CustomerDTO;
import com.example.store.service.CustomerService;

import lombok.RequiredArgsConstructor;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.Set;

@RestController
@RequestMapping({"/customers", "/customer"})
@RequiredArgsConstructor
public class CustomerController {

    private static final Set<String> ALLOWED_SORT_PROPERTIES = Set.of("id", "name");

    private final CustomerService customerService;

    @GetMapping
    public Page<CustomerDTO> getAllCustomers(@RequestParam(required = false) String query, Pageable pageable) {
        validateSort(pageable);
        if (query == null || query.isBlank()) {
            return customerService.getAllCustomers(pageable);
        }
        String pattern = "%" + escapeLikeWildcards(query) + "%";
        return customerService.getAllCustomers(pageable, pattern);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CustomerDTO createCustomer(@RequestBody CreateCustomerRequest request) {
        return customerService.createCustomer(request);
    }

    private void validateSort(Pageable pageable) {
        pageable.getSort().forEach(order -> {
            String property = order.getProperty();
            if (!ALLOWED_SORT_PROPERTIES.contains(property)) {
                throw new IllegalArgumentException("Invalid sort property: " + property);
            }
        });
    }

    private String escapeLikeWildcards(String input) {
        return input.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
