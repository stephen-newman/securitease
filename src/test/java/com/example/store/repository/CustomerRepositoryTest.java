package com.example.store.repository;

import com.example.store.entity.Customer;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.data.domain.PageRequest;

import io.zonky.test.db.AutoConfigureEmbeddedDatabase;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@AutoConfigureEmbeddedDatabase(
        type = AutoConfigureEmbeddedDatabase.DatabaseType.POSTGRES,
        provider = AutoConfigureEmbeddedDatabase.DatabaseProvider.EMBEDDED)
class CustomerRepositoryTest {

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
    void findByNameIlike_matchesCaseInsensitiveSubstring() {
        Customer alice = new Customer();
        alice.setName("Alice Smith");
        Customer bob = new Customer();
        bob.setName("Bob Jones");
        Customer charlie = new Customer();
        charlie.setName("Charlie");
        entityManager.persist(alice);
        entityManager.persist(bob);
        entityManager.persist(charlie);
        entityManager.flush();

        var page = customerRepository.findByNameIlike("%alice%", PageRequest.of(0, 10));

        assertThat(page.getContent()).hasSize(1);
        assertThat(page.getContent().get(0).getName()).isEqualTo("Alice Smith");
    }

    @Test
    void findByNameIlike_escapesWildcards() {
        Customer customer = new Customer();
        customer.setName("100%discount_");
        entityManager.persist(customer);
        entityManager.flush();

        var page = customerRepository.findByNameIlike("%100\\%discount\\_%", PageRequest.of(0, 10));

        assertThat(page.getContent()).hasSize(1);
        assertThat(page.getContent().get(0).getName()).isEqualTo("100%discount_");
    }

    @Test
    void customerNameTrigramIndex_isCreatedWithGinTrgmOps() {
        String indexDef = (String) entityManager
                .getEntityManager()
                .createNativeQuery("SELECT indexdef FROM pg_indexes WHERE indexname = 'idx_customer_name_gin_trgm'")
                .getSingleResult();

        assertThat(indexDef).contains("gin_trgm_ops");
    }
}
