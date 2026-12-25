package com.medicare.audit.persistence;

import static org.junit.jupiter.api.Assertions.*;

import com.medicare.auth.domain.User;
import com.medicare.auth.persistence.UserRepository;
import com.medicare.audit.domain.AuditEvent;
import com.medicare.support.IsolatedMySqlInitializer;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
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
class AuditEventRepositoryTest {
    @Autowired AuditEventRepository records;
    @Autowired UserRepository users;
    @Autowired JdbcTemplate jdbc;
    @PersistenceContext EntityManager em;

    private final String key = UUID.randomUUID().toString();
    private User actor;

    @BeforeEach
    void fixtures() {
        actor = users.saveAndFlush(new User("Operator", key + "@example.test", "disabled-test-fixture"));
    }

    private AuditEvent append(User user, String target, Long targetId, String correlation) {
        var event = new AuditEvent(user, "READ", target, targetId, "SUCCESS", correlation);
        em.persist(event);
        em.flush();
        return event;
    }

    @Test
    void reloadsMetadataAndOptionalReferences() {
        var saved = append(actor, "MEDICINE", actor.id(), key);
        var anonymous = append(null, "MEDICINE", actor.id(), key);
        var untargeted = append(actor, "CATEGORY", null, key);
        assertNotNull(saved.id());
        em.clear();
        var found = records.findById(saved.id()).orElseThrow();
        assertNotNull(found.createdAt());
        assertEquals(actor.id(), found.actor().id());
        assertEquals("READ", found.action());
        assertEquals("MEDICINE", found.targetType());
        assertEquals(actor.id(), found.targetId());
        assertEquals("SUCCESS", found.outcome());
        assertEquals(key, found.correlationId());
        assertNull(records.findById(anonymous.id()).orElseThrow().actor());
        assertNull(records.findById(untargeted.id()).orElseThrow().targetId());
    }

    @Test
    void filtersAndPagesWithExplicitTimestampAndIdOrdering() {
        var first = append(actor, "MEDICINE", actor.id(), key);
        var second = append(actor, "CATEGORY", actor.id(), key);
        var third = append(actor, "MEDICINE", actor.id() + 1, key + "-other");
        var anonymous = append(null, "MEDICINE", actor.id(), key);
        jdbc.update("UPDATE audit_events SET created_at = CASE WHEN id = ? THEN " +
                "'2025-02-01' ELSE '2025-01-01' END WHERE id IN (?, ?, ?, ?)",
                first.id(), first.id(), second.id(), third.id(), anonymous.id());
        em.clear();
        var sort = Sort.by(Sort.Direction.DESC, "createdAt", "id");
        var request = PageRequest.of(0, 2, sort);
        var page = records.findByActorId(actor.id(), request);
        assertEquals(3, page.getTotalElements());
        assertEquals(2, page.getTotalPages());
        assertEquals(List.of(first.id(), third.id()), page.map(AuditEvent::id).getContent());
        assertEquals(List.of(second.id()),
                records.findByActorId(actor.id(), request.next()).map(AuditEvent::id).getContent());
        var correlated = records.findByCorrelationId(key, request);
        assertEquals(3, correlated.getTotalElements());
        assertEquals(List.of(first.id(), anonymous.id()), correlated.map(AuditEvent::id).getContent());
        var targets = records.findByTargetTypeAndTargetId("MEDICINE", actor.id(), request);
        assertEquals(2, targets.getTotalElements());
        assertEquals(List.of(first.id(), anonymous.id()), targets.map(AuditEvent::id).getContent());
    }

    @Test
    void rejectsMissingActorAndPreservesOriginalActor() {
        Long id = append(actor, "CATEGORY", null, key).id();
        em.clear();
        var failure = assertThrows(DataIntegrityViolationException.class, () ->
                jdbc.update("UPDATE audit_events SET actor_id = -1 WHERE id = ?", id));
        var cause = assertInstanceOf(SQLIntegrityConstraintViolationException.class,
                failure.getMostSpecificCause());
        assertEquals("23000", cause.getSQLState());
        // MySQL may hide parent-table details depending on the account's privileges.
        int code = cause.getErrorCode();
        assertTrue(code == 1216 || code == 1452, "Unexpected MySQL foreign-key error code: " + code);
        assertEquals(actor.id(), records.findById(id).orElseThrow().actor().id());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "action = NULL|1048", "target_type = NULL|1048",
        "outcome = NULL|1048", "correlation_id = NULL|1048", "action = ' '|3819",
        "target_type = ' '|3819", "outcome = ' '|3819", "correlation_id = ' '|3819"
    })
    void mysqlEnforcesConstraints(String assignment, int errorCode) {
        Long id = append(actor, "CATEGORY", null, key).id();
        em.clear();
        var failure = assertThrows(DataAccessException.class, () ->
                jdbc.update("UPDATE audit_events SET " + assignment + " WHERE id = ?", id));
        assertEquals(errorCode, assertInstanceOf(SQLException.class, failure.getMostSpecificCause()).getErrorCode());
    }

    @Test
    void rollbackDiscardsFlushedRecord() {
        Long id = append(actor, "CATEGORY", null, key).id();
        em.clear();
        assertTrue(records.existsById(id));
        TestTransaction.flagForRollback();
        TestTransaction.end();
        assertFalse(records.existsById(id));
    }
}
