package com.medicare.inventory.persistence;

import static org.junit.jupiter.api.Assertions.*;

import com.medicare.auth.domain.User;
import com.medicare.auth.persistence.UserRepository;
import com.medicare.catalog.domain.Category;
import com.medicare.catalog.domain.Medicine;
import com.medicare.catalog.persistence.CategoryRepository;
import com.medicare.catalog.persistence.MedicineRepository;
import com.medicare.inventory.domain.InventoryMovement;
import com.medicare.support.IsolatedMySqlInitializer;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.transaction.TestTransaction;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(properties = {
    "spring.datasource.url=${TEST_DB_URL}",
    "spring.datasource.username=${TEST_DB_USERNAME}",
    "spring.datasource.password=${TEST_DB_PASSWORD}",
    "medicare.jwt.secret=${TEST_JWT_SECRET}",
    "spring.flyway.enabled=false",
    "spring.jpa.hibernate.ddl-auto=validate"
})
@ContextConfiguration(initializers = IsolatedMySqlInitializer.class)
@Transactional
class InventoryMovementRepositoryTest {
    @Autowired InventoryMovementRepository records;
    @Autowired UserRepository users;
    @Autowired JdbcTemplate jdbc;
    @PersistenceContext EntityManager em;
    @Autowired CategoryRepository categories;
    @Autowired MedicineRepository medicines;
    private Medicine medicine;

    private final String key = UUID.randomUUID().toString();
    private User actor;

    @BeforeEach
    void fixtures() {
        actor = users.saveAndFlush(new User("Operator", key + "@example.test", "disabled-test-fixture"));
        Category category = categories.saveAndFlush(new Category(key));
        medicine = createMedicine(category);
    }

    private Medicine createMedicine(Category category) {
        return medicines.saveAndFlush(new Medicine(category, UUID.randomUUID().toString(), "Test pack",
                "Lab", "Box", "Synthetic", null, BigDecimal.ONE, false));
    }

    private InventoryMovement append(Medicine item, int delta, int balance) {
        return records.saveAndFlush(new InventoryMovement(item, actor, "ADJUSTMENT", delta, balance, "Count"));
    }

    @Test
    void reloadsAdjustmentAndRelationships() {
        var saved = append(medicine, 3, 3);
        assertNotNull(saved.id());
        em.clear();
        var found = records.findById(saved.id()).orElseThrow();
        assertNotNull(found.createdAt());
        assertEquals(medicine.id(), found.medicine().id());
        assertEquals(actor.id(), found.actor().id());
        assertEquals("ADJUSTMENT", found.kind());
        assertEquals(3, found.delta());
        assertEquals(3, found.balance());
        assertEquals("Count", found.reason());
    }

    @Test
    void pagesOnlyRequestedMedicineWithTimestampThenIdDescending() {
        var first = append(medicine, 5, 5);
        var second = append(medicine, -2, 3);
        var third = append(medicine, -3, 0);
        append(createMedicine(medicine.category()), 1, 1);
        // Force a timestamp tie and make the smallest ID newest to detect ID-only sorting.
        jdbc.update("UPDATE inventory_movements SET created_at = CASE WHEN id = ? THEN " +
                "'2025-02-01' ELSE '2025-01-01' END WHERE medicine_id = ?", first.id(), medicine.id());
        em.clear();
        var page = records.findByMedicineIdOrderByCreatedAtDescIdDesc(medicine.id(), PageRequest.of(0, 2));
        assertEquals(3, page.getTotalElements());
        assertEquals(2, page.getTotalPages());
        assertEquals(List.of(first.id(), third.id()), page.map(InventoryMovement::id).getContent());
        assertEquals(-3, page.getContent().get(1).delta());
        assertEquals(0, page.getContent().get(1).balance());
        var last = records.findByMedicineIdOrderByCreatedAtDescIdDesc(medicine.id(), PageRequest.of(1, 2));
        assertEquals(List.of(second.id()), last.map(InventoryMovement::id).getContent());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "delta = 0|3819", "balance = -1|3819", "reason = NULL|1048", "reason = ' '|3819",
        "kind = 'SALE'|3819", "medicine_id = -1|1452", "actor_id = -1|1452"
    })
    void mysqlEnforcesConstraints(String assignment, int errorCode) {
        Long id = append(medicine, 1, 1).id();
        em.clear();
        var failure = assertThrows(DataAccessException.class, () ->
                jdbc.update("UPDATE inventory_movements SET " + assignment + " WHERE id = ?", id));
        assertEquals(errorCode, assertInstanceOf(SQLException.class, failure.getMostSpecificCause()).getErrorCode());
    }

    @Test
    void rollbackDiscardsFlushedRecord() {
        Long id = append(medicine, 1, 1).id();
        em.clear();
        assertTrue(records.existsById(id));
        TestTransaction.flagForRollback();
        TestTransaction.end();
        assertFalse(records.existsById(id));
    }
}
