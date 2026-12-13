package com.example.store.controller;

import com.example.store.dto.CreateCustomerRequest;
import com.example.store.dto.CustomerDTO;
import com.example.store.exception.GlobalExceptionHandler;
import com.example.store.mapper.CustomerMapper;
import com.example.store.service.CustomerService;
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

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(CustomerController.class)
@ComponentScan(basePackageClasses = {CustomerMapper.class, GlobalExceptionHandler.class})
class CustomerControllerTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private CustomerService customerService;

    private CustomerDTO customerDTO;

    @BeforeEach
    void setUp() {
        customerDTO = new CustomerDTO();
        customerDTO.setId(1L);
        customerDTO.setName("John Doe");
    }

    @Test
    void testCreateCustomer() throws Exception {
        CreateCustomerRequest request = new CreateCustomerRequest();
        request.setName("John Doe");

        when(customerService.createCustomer(any(CreateCustomerRequest.class))).thenReturn(customerDTO);

        mockMvc.perform(post("/customer")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("John Doe"));
    }

    @Test
    void testGetAllCustomers() throws Exception {
        Page<CustomerDTO> page = new PageImpl<>(java.util.List.of(customerDTO), PageRequest.of(0, 20), 1);

        when(customerService.getAllCustomers(any(org.springframework.data.domain.Pageable.class)))
                .thenReturn(page);

        mockMvc.perform(get("/customer").param("sort", "name"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].name").value("John Doe"));
    }

    @Test
    void testGetCustomersWithQuery() throws Exception {
        Page<CustomerDTO> page = new PageImpl<>(java.util.List.of(customerDTO), PageRequest.of(0, 20), 1);

        when(customerService.getAllCustomers(any(org.springframework.data.domain.Pageable.class), eq("%john%")))
                .thenReturn(page);

        mockMvc.perform(get("/customer").param("query", "john"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].name").value("John Doe"));
    }

    @Test
    void testGetCustomersWithWildcardEscaping() throws Exception {
        Page<CustomerDTO> page = new PageImpl<>(java.util.List.of(customerDTO), PageRequest.of(0, 20), 1);

        when(customerService.getAllCustomers(
                        any(org.springframework.data.domain.Pageable.class), eq("%100\\%discount\\_%")))
                .thenReturn(page);

        mockMvc.perform(get("/customer").param("query", "100%discount_"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].name").value("John Doe"));
    }

    @Test
    void testGetCustomersWithInvalidSort_returns400() throws Exception {
        mockMvc.perform(get("/customer").param("sort", "description")).andExpect(status().isBadRequest());
    }

    @Test
    void testGetAllCustomersPluralAlias() throws Exception {
        Page<CustomerDTO> page = new PageImpl<>(java.util.List.of(customerDTO), PageRequest.of(0, 20), 1);

        when(customerService.getAllCustomers(any(org.springframework.data.domain.Pageable.class)))
                .thenReturn(page);

        mockMvc.perform(get("/customers"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].name").value("John Doe"));
    }
}
