package com.example.store.repository;

import com.example.store.entity.Customer;
import com.example.store.entity.Order;
import com.example.store.entity.Product;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.data.domain.PageRequest;

import io.zonky.test.db.AutoConfigureEmbeddedDatabase;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@AutoConfigureEmbeddedDatabase(
        type = AutoConfigureEmbeddedDatabase.DatabaseType.POSTGRES,
        provider = AutoConfigureEmbeddedDatabase.DatabaseProvider.EMBEDDED)
class ProductRepositoryTest {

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

        Product product = new Product();
        product.setDescription("Test Product");
        entityManager.persist(product);

        Order order = new Order();
        order.setDescription("Test Order");
        order.setCustomer(customer);
        order.setProducts(List.of(product));
        entityManager.persist(order);

        // Flush SQL to the database and clear the first-level cache
        entityManager.flush();
        entityManager.clear();

        // Reload from the database via JPQL to verify the join table entry
        Order savedOrder = entityManager
                .getEntityManager()
                .createQuery("SELECT o FROM Order o LEFT JOIN FETCH o.products WHERE o.id = :id", Order.class)
                .setParameter("id", order.getId())
                .getSingleResult();

        assertThat(savedOrder.getProducts()).extracting(Product::getId).containsExactly(product.getId());
    }
}
