package com.example.store.service;

import com.example.store.dto.CreateOrderRequest;
import com.example.store.dto.OrderDTO;
import com.example.store.entity.Customer;
import com.example.store.entity.Order;
import com.example.store.entity.Product;
import com.example.store.mapper.OrderMapper;
import com.example.store.repository.CustomerRepository;
import com.example.store.repository.OrderRepository;
import com.example.store.repository.ProductRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;

import io.zonky.test.db.AutoConfigureEmbeddedDatabase;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
@AutoConfigureEmbeddedDatabase(
        type = AutoConfigureEmbeddedDatabase.DatabaseType.POSTGRES,
        provider = AutoConfigureEmbeddedDatabase.DatabaseProvider.EMBEDDED)
@ComponentScan(basePackageClasses = {OrderService.class, OrderMapper.class})
class OrderServiceTest {

    @Autowired
    private OrderService orderService;

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private TestEntityManager entityManager;

    @BeforeEach
    void setUp() {
        orderRepository.deleteAll();
        customerRepository.deleteAll();
        productRepository.deleteAll();
        entityManager.flush();
    }

    @Test
    void getAllOrders_returnsPaginatedPageWithCustomerLoaded() {
        Customer customer = new Customer();
        customer.setName("John Doe");
        entityManager.persist(customer);

        Order order = new Order();
        order.setDescription("Test Order");
        order.setCustomer(customer);
        entityManager.persist(order);
        entityManager.flush();

        Page<OrderDTO> page = orderService.getAllOrders(PageRequest.of(0, 10));

        assertThat(page.getTotalElements()).isEqualTo(1);
        assertThat(page.getContent()).hasSize(1);
        OrderDTO dto = page.getContent().get(0);
        assertThat(dto.getDescription()).isEqualTo("Test Order");
        assertThat(dto.getCustomer().getName()).isEqualTo("John Doe");
    }

    @Test
    void createOrder_persistsOrderWithCustomer() {
        Customer customer = new Customer();
        customer.setName("Jane Doe");
        entityManager.persist(customer);

        Product product = new Product();
        product.setDescription("Test Product");
        entityManager.persist(product);
        entityManager.flush();

        CreateOrderRequest request = new CreateOrderRequest();
        request.setDescription("New Order");
        request.setCustomerId(customer.getId());
        request.setProductIds(List.of(product.getId()));

        OrderDTO dto = orderService.createOrder(request);

        assertThat(dto.getId()).isNotNull();
        assertThat(dto.getDescription()).isEqualTo("New Order");
        assertThat(dto.getCustomer().getName()).isEqualTo("Jane Doe");

        Order saved = orderRepository.findById(dto.getId()).orElseThrow();
        assertThat(saved.getCustomer().getId()).isEqualTo(customer.getId());
    }

    @Test
    void createOrder_throwsWhenCustomerNotFound() {
        CreateOrderRequest request = new CreateOrderRequest();
        request.setDescription("Orphan Order");
        request.setCustomerId(999L);

        assertThatThrownBy(() -> orderService.createOrder(request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Customer not found");
    }
}
