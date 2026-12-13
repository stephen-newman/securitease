package com.example.store.service;

import com.example.store.dto.CreateCustomerRequest;
import com.example.store.dto.CustomerDTO;
import com.example.store.entity.Customer;
import com.example.store.mapper.CustomerMapper;
import com.example.store.repository.CustomerRepository;

import lombok.RequiredArgsConstructor;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CustomerService {

    private final CustomerRepository customerRepository;
    private final CustomerMapper customerMapper;

    public Page<CustomerDTO> getAllCustomers(Pageable pageable) {
        return customerRepository.findAll(pageable).map(customerMapper::customerToCustomerDTO);
    }

    public Page<CustomerDTO> getAllCustomers(Pageable pageable, String pattern) {
        if (pattern == null) {
            return getAllCustomers(pageable);
        }
        return customerRepository.findByNameIlike(pattern, pageable).map(customerMapper::customerToCustomerDTO);
    }

    @Transactional
    public CustomerDTO createCustomer(CreateCustomerRequest request) {
        Customer customer = new Customer();
        customer.setName(request.getName());
        Customer saved = customerRepository.save(customer);
        return customerMapper.customerToCustomerDTO(saved);
    }
}
