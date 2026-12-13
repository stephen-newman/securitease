package com.example.store.controller;

import com.example.store.dto.CreateProductRequest;
import com.example.store.dto.ProductDTO;
import com.example.store.service.ProductService;

import lombok.RequiredArgsConstructor;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.Set;

@RestController
@RequestMapping({"/products", "/product"})
@RequiredArgsConstructor
public class ProductController {

    private static final Set<String> ALLOWED_SORT_PROPERTIES = Set.of("id", "description");

    private final ProductService productService;

    @GetMapping
    public Page<ProductDTO> getAllProducts(Pageable pageable) {
        validateSort(pageable);
        return productService.getAllProducts(pageable);
    }

    @GetMapping("/{id}")
    public ProductDTO getProductById(@PathVariable Long id) {
        return productService.getProductById(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ProductDTO createProduct(@RequestBody CreateProductRequest request) {
        return productService.createProduct(request);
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
