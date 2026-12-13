package com.example.store.controller;

import com.example.store.dto.CreateProductRequest;
import com.example.store.dto.ProductDTO;
import com.example.store.exception.GlobalExceptionHandler;
import com.example.store.mapper.ProductMapper;
import com.example.store.service.ProductService;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(ProductController.class)
@ComponentScan(basePackageClasses = {ProductMapper.class, GlobalExceptionHandler.class})
class ProductControllerTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private ProductService productService;

    private ProductDTO productDTO;

    @BeforeEach
    void setUp() {
        productDTO = new ProductDTO();
        productDTO.setId(1L);
        productDTO.setDescription("Test Product");
        productDTO.setOrderIds(List.of(1L, 2L));
    }

    @Test
    void testCreateProduct() throws Exception {
        CreateProductRequest request = new CreateProductRequest();
        request.setDescription("Test Product");

        when(productService.createProduct(any(CreateProductRequest.class))).thenReturn(productDTO);

        mockMvc.perform(post("/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.description").value("Test Product"))
                .andExpect(jsonPath("$.orderIds[0]").value(1))
                .andExpect(jsonPath("$.orderIds[1]").value(2));
    }

    @Test
    void testGetAllProducts() throws Exception {
        Page<ProductDTO> page = new PageImpl<>(List.of(productDTO), PageRequest.of(0, 20), 1);

        when(productService.getAllProducts(any(org.springframework.data.domain.Pageable.class)))
                .thenReturn(page);

        mockMvc.perform(get("/products"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(1))
                .andExpect(jsonPath("$.content[0].description").value("Test Product"))
                .andExpect(jsonPath("$.content[0].orderIds[0]").value(1));
    }

    @Test
    void testGetProductById_found() throws Exception {
        when(productService.getProductById(1L)).thenReturn(productDTO);

        mockMvc.perform(get("/products/{id}", 1L))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.description").value("Test Product"))
                .andExpect(jsonPath("$.orderIds[0]").value(1));
    }

    @Test
    void testGetProductById_notFound() throws Exception {
        when(productService.getProductById(999L))
                .thenThrow(new com.example.store.exception.ProductNotFoundException(999L));

        mockMvc.perform(get("/products/{id}", 999L)).andExpect(status().isNotFound());
    }

    @Test
    void testGetAllProductsWithInvalidSort_returns400() throws Exception {
        mockMvc.perform(get("/products").param("sort", "name")).andExpect(status().isBadRequest());
    }

    @Test
    void testGetAllProductsSingularAlias() throws Exception {
        Page<ProductDTO> page = new PageImpl<>(List.of(productDTO), PageRequest.of(0, 20), 1);

        when(productService.getAllProducts(any(org.springframework.data.domain.Pageable.class)))
                .thenReturn(page);

        mockMvc.perform(get("/product"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].description").value("Test Product"));
    }

    @Test
    void testGetProductByIdSingularAlias() throws Exception {
        when(productService.getProductById(1L)).thenReturn(productDTO);

        mockMvc.perform(get("/product/{id}", 1L))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1));
    }
}
