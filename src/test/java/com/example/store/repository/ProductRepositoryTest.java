package com.example.store.repository;

import com.example.store.entity.Customer;
import com.example.store.entity.Order;
import com.example.store.entity.Product;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.data.domain.PageRequest;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class ProductRepositoryTest {

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private TestEntityManager entityManager;

    @BeforeEach
    void setUp() {
        productRepository.deleteAll();
        orderRepository.deleteAll();
        entityManager.flush();
    }

    @Test
    void findAll_returnsPaginatedProductsWithOrders() {
        Product product = new Product();
        product.setDescription("Test Product");
        entityManager.persist(product);
        entityManager.flush();

        var page = productRepository.findAll(PageRequest.of(0, 10));

        assertThat(page.getContent()).hasSize(1);
        assertThat(page.getContent().get(0).getDescription()).isEqualTo("Test Product");
    }

    @Test
    void findById_returnsProductWithOrders() {
        Product product = new Product();
        product.setDescription("Test Product");
        entityManager.persist(product);
        entityManager.flush();

        var found = productRepository.findById(product.getId());

        assertThat(found).isPresent();
        assertThat(found.get().getDescription()).isEqualTo("Test Product");
    }

    @Test
    void orderProductJoinTable_created() {
        Customer customer = new Customer();
        customer.setName("Test Customer");
        entityManager.persist(customer);
        entityManager.flush();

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

        var count = entityManager
                .getEntityManager()
                .createNativeQuery("SELECT COUNT(*) FROM order_product WHERE order_id = ? AND product_id = ?")
                .setParameter(1, order.getId())
                .setParameter(2, product.getId())
                .getSingleResult();

        assertThat(((Number) count).longValue()).isEqualTo(1L);
    }
}
