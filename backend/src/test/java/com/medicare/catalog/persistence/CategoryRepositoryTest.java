package com.medicare.catalog.persistence;

import static org.junit.jupiter.api.Assertions.*;

import com.medicare.catalog.domain.Category;
import com.medicare.support.IsolatedMySqlInitializer;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Pageable;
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
class CategoryRepositoryTest {
    @Autowired CategoryRepository categories;
    @PersistenceContext EntityManager entityManager;

    private final String name = "Nutrition-" + UUID.randomUUID();

    private Category reload(Category category) {
        categories.flush();
        entityManager.clear();
        return categories.findById(category.id()).orElseThrow();
    }

    @Test
    void persistsDefaultsAndFindsByNameIgnoringCase() {
        Category saved = categories.saveAndFlush(new Category(name));
        assertNotNull(saved.id());
        entityManager.clear();
        assertTrue(categories.existsByNameIgnoreCase(name.toLowerCase(java.util.Locale.ROOT)));
        Category found = categories.findByNameIgnoreCase(name.toUpperCase(java.util.Locale.ROOT)).orElseThrow();
        assertEquals(saved.id(), found.id());
        assertEquals(name, found.name());
        assertTrue(found.active());
        assertEquals(0, found.version());
        assertNotNull(found.createdAt());
        assertNotNull(found.updatedAt());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void databaseRejectsDuplicateNames(boolean changeCase) {
        categories.saveAndFlush(new Category(name));
        entityManager.clear();
        String duplicate = changeCase ? name.toUpperCase(java.util.Locale.ROOT) : name;
        assertThrows(DataIntegrityViolationException.class,
                () -> categories.saveAndFlush(new Category(duplicate)));
    }

    @Test
    void incrementsVersionAndPreservesCreationTime() {
        Category saved = reload(categories.save(new Category(name)));
        long version = saved.version();
        saved.rename(name + "-new");
        Category updated = reload(saved);
        assertEquals(name + "-new", updated.name());
        assertEquals(version + 1, updated.version());
        assertEquals(saved.createdAt(), updated.createdAt());
        assertFalse(updated.updatedAt().isBefore(updated.createdAt()));
    }

    @Test
    void filtersByActiveState() {
        Category active = categories.save(new Category(name));
        Category inactive = categories.save(new Category(name + "-inactive"));
        inactive.deactivate();
        categories.flush();
        entityManager.clear();
        var enabled = categories.findByActiveTrue(Pageable.unpaged()).map(Category::id).getContent();
        assertTrue(enabled.contains(active.id()));
        assertFalse(enabled.contains(inactive.id()));
        var disabled = categories.findByActive(false, Pageable.unpaged()).map(Category::id).getContent();
        assertTrue(disabled.contains(inactive.id()));
        assertFalse(disabled.contains(active.id()));
    }

    @Test
    void loadsWithPessimisticWriteLockInTransaction() {
        Category saved = categories.saveAndFlush(new Category(name));
        entityManager.clear();
        Category locked = categories.findByIdForUpdate(saved.id()).orElseThrow();
        assertEquals(saved.id(), locked.id());
        assertEquals(LockModeType.PESSIMISTIC_WRITE, entityManager.getLockMode(locked));
    }
}
