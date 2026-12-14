package com.example.store.service;

import com.example.store.dto.CreateProductRequest;
import com.example.store.dto.ProductDTO;
import com.example.store.entity.Customer;
import com.example.store.entity.Order;
import com.example.store.entity.Product;
import com.example.store.mapper.ProductMapper;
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

@DataJpaTest
@AutoConfigureEmbeddedDatabase(
        type = AutoConfigureEmbeddedDatabase.DatabaseType.POSTGRES,
        provider = AutoConfigureEmbeddedDatabase.DatabaseProvider.EMBEDDED)
@ComponentScan(basePackageClasses = {ProductService.class, ProductMapper.class})
class ProductServiceTest {

    @Autowired
    private ProductService productService;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private TestEntityManager entityManager;

    @BeforeEach
    void setUp() {
        orderRepository.deleteAll();
        entityManager.flush();
        productRepository.deleteAll();
        entityManager.flush();
    }

    @Test
    void getAllProducts_returnsPaginatedPage() {
        Product product = new Product();
        product.setDescription("Test Product");
        entityManager.persist(product);
        entityManager.flush();

        Page<ProductDTO> page = productService.getAllProducts(PageRequest.of(0, 10));

        assertThat(page.getTotalElements()).isEqualTo(1);
        assertThat(page.getContent()).hasSize(1);
        ProductDTO dto = page.getContent().get(0);
        assertThat(dto.getDescription()).isEqualTo("Test Product");
    }

    @Test
    void getProductById_returnsProduct() {
        Product product = new Product();
        product.setDescription("Test Product");
        entityManager.persist(product);
        entityManager.flush();

        ProductDTO dto = productService.getProductById(product.getId());

        assertThat(dto.getId()).isEqualTo(product.getId());
        assertThat(dto.getDescription()).isEqualTo("Test Product");
    }

    @Test
    void getProductById_returnsOrderIds() {
        Customer customer = new Customer();
        customer.setName("Jane Doe");
        entityManager.persist(customer);

        Product product = new Product();
        product.setDescription("Test Product");
        entityManager.persist(product);
        entityManager.flush();

        Order order = new Order();
        order.setDescription("Test Order");
        order.setCustomer(customer);
        order.setProducts(List.of(product));
        entityManager.persist(order);
        entityManager.flush();

        entityManager.clear();

        ProductDTO dto = productService.getProductById(product.getId());

        assertThat(dto.getOrderIds()).containsExactly(order.getId());
    }

    @Test
    void createProduct_persistsProduct() {
        CreateProductRequest request = new CreateProductRequest();
        request.setDescription("New Product");

        ProductDTO dto = productService.createProduct(request);

        assertThat(dto.getId()).isNotNull();
        assertThat(dto.getDescription()).isEqualTo("New Product");

        Product saved = productRepository.findById(dto.getId()).orElseThrow();
        assertThat(saved.getDescription()).isEqualTo("New Product");
    }
}
