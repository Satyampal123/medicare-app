package com.medicare.catalog.persistence;

import static org.junit.jupiter.api.Assertions.*;

import com.medicare.catalog.domain.Category;
import com.medicare.catalog.domain.Medicine;
import com.medicare.support.IsolatedMySqlInitializer;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.UUID;
import org.hibernate.Hibernate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ContextConfiguration;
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
class MedicineRepositoryTest {
    @Autowired MedicineRepository medicines;
    @Autowired CategoryRepository categories;
    @Autowired JdbcTemplate jdbc;
    @PersistenceContext EntityManager entityManager;

    private final String sku = "TEST-" + UUID.randomUUID();
    private Category category;

    @BeforeEach
    void createCategory() {
        category = categories.saveAndFlush(new Category("Nutrition-" + UUID.randomUUID()));
    }

    private Medicine save(String code) {
        return medicines.saveAndFlush(new Medicine(category, code, "Vitamins", "Lab", "Box",
                "Description", null, new BigDecimal("19.95"), true));
    }

    @Test
    void reloadsBySkuWithLazyCategory() {
        Medicine saved = save(sku);
        assertNotNull(saved.id());
        entityManager.clear();
        assertTrue(medicines.existsBySku(sku));
        Medicine found = medicines.findBySku(sku).orElseThrow();
        assertEquals(saved.id(), found.id());
        assertFalse(Hibernate.isInitialized(found.category()));
        assertEquals(category.id(), found.category().id());
        assertEquals("Description", found.description());
        assertEquals(new BigDecimal("19.95"), found.price());
        assertTrue(found.requiresPrescription());
        assertNull(found.imageKey());
        assertTrue(found.active());
        assertEquals(0, found.stock());
        assertEquals(0, found.version());
        assertNotNull(found.createdAt());
        assertNotNull(found.updatedAt());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void rejectsDuplicateSku(boolean changeCase) {
        save(sku);
        String duplicate = changeCase ? sku.toLowerCase(java.util.Locale.ROOT) : sku;
        assertThrows(DataIntegrityViolationException.class, () -> save(duplicate));
    }

    @ParameterizedTest
    @ValueSource(strings = {"price = 0", "stock = -1", "version = -1", "active = 2",
            "requires_prescription = 2", "name = ' '", "sku = ' '"})
    void mysqlRejectsInvalidData(String assignment) {
        Long id = save(sku).id();
        entityManager.clear();
        DataAccessException failure = assertThrows(DataAccessException.class, () ->
                jdbc.update("UPDATE medicines SET " + assignment + " WHERE id = ?", id));
        SQLException sql = assertInstanceOf(SQLException.class, failure.getMostSpecificCause());
        assertEquals(3819, sql.getErrorCode(), "Expected a MySQL CHECK violation");
    }

    @Test
    void rejectsMissingCategoryReference() {
        Long id = save(sku).id();
        entityManager.clear();
        assertThrows(DataIntegrityViolationException.class, () ->
                jdbc.update("UPDATE medicines SET category_id = -1 WHERE id = ?", id));
    }

    @Test
    void editsPreserveExistingStockAndIncrementVersion() {
        Long id = save(sku).id();
        jdbc.update("UPDATE medicines SET stock = 7 WHERE id = ?", id);
        entityManager.clear();
        Medicine item = medicines.findById(id).orElseThrow();
        long version = item.version();
        assertTrue(medicines.existsByCategoryIdAndActiveTrue(category.id()));
        item.updateDetails(item.category(), "New", "Lab", "Box", "Details", "image", BigDecimal.TEN, false);
        item.deactivate();
        medicines.flush();
        entityManager.clear();
        Medicine updated = medicines.findBySku(sku).orElseThrow();
        assertEquals(version + 1, updated.version());
        assertEquals("New", updated.name());
        assertEquals(7, updated.stock());
        assertEquals(item.createdAt(), updated.createdAt());
        assertFalse(updated.updatedAt().isBefore(updated.createdAt()));
        assertFalse(medicines.existsByCategoryIdAndActiveTrue(category.id()));
    }

    @Test
    void acquiresWriteLockInTransaction() {
        Long id = save(sku).id();
        entityManager.clear();
        Medicine locked = medicines.findByIdForUpdate(id).orElseThrow();
        assertEquals(id, locked.id());
        assertEquals(LockModeType.PESSIMISTIC_WRITE, entityManager.getLockMode(locked));
    }
}
