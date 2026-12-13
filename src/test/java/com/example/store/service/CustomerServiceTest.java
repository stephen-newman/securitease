package com.example.store.service;

import com.example.store.dto.CreateCustomerRequest;
import com.example.store.dto.CustomerDTO;
import com.example.store.entity.Customer;
import com.example.store.mapper.CustomerMapper;
import com.example.store.repository.CustomerRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;

import io.zonky.test.db.AutoConfigureEmbeddedDatabase;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@AutoConfigureEmbeddedDatabase(
        type = AutoConfigureEmbeddedDatabase.DatabaseType.POSTGRES,
        provider = AutoConfigureEmbeddedDatabase.DatabaseProvider.EMBEDDED)
@ComponentScan(basePackageClasses = {CustomerService.class, CustomerMapper.class})
class CustomerServiceTest {

    @Autowired
    private CustomerService customerService;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private TestEntityManager entityManager;

    @BeforeEach
    void setUp() {
        customerRepository.deleteAll();
        entityManager.flush();
    }

    @Test
    void getAllCustomers_returnsPaginatedPage() {
        Customer customer1 = new Customer();
        customer1.setName("Alice");
        Customer customer2 = new Customer();
        customer2.setName("Bob");
        entityManager.persist(customer1);
        entityManager.persist(customer2);
        entityManager.flush();

        Page<CustomerDTO> page = customerService.getAllCustomers(PageRequest.of(0, 10));

        assertThat(page.getTotalElements()).isEqualTo(2);
        assertThat(page.getContent()).hasSize(2);
        assertThat(page.getContent().get(0).getName()).isIn("Alice", "Bob");
        assertThat(page.getContent().get(1).getName()).isIn("Alice", "Bob");
    }

    @Test
    void createCustomer_persistsAndMapsToDto() {
        CreateCustomerRequest request = new CreateCustomerRequest();
        request.setName("John Doe");

        CustomerDTO dto = customerService.createCustomer(request);

        assertThat(dto.getId()).isNotNull();
        assertThat(dto.getName()).isEqualTo("John Doe");

        Customer saved = customerRepository.findById(dto.getId()).orElseThrow();
        assertThat(saved.getName()).isEqualTo("John Doe");
    }
}
