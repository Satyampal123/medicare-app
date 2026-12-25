package com.medicare.audit.application;

import static com.medicare.audit.domain.AuditAction.*;
import static com.medicare.common.error.ApiErrorCode.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.doReturn;

import com.medicare.audit.application.AuditContextResolver.AuditContext;
import com.medicare.auth.domain.Role;
import com.medicare.auth.domain.User;
import com.medicare.auth.persistence.UserRepository;
import com.medicare.catalog.domain.Category;
import com.medicare.catalog.persistence.CategoryRepository;
import com.medicare.common.error.ApiErrorCode;
import com.medicare.common.error.ApiException;
import com.medicare.common.request.CorrelationIdFilter;
import com.medicare.common.request.RequestIds;
import com.medicare.support.IsolatedMySqlInitializer;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.slf4j.MDC;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

@SpringBootTest(properties = {
    "spring.datasource.url=${TEST_DB_URL}",
    "spring.datasource.username=${TEST_DB_USERNAME}",
    "spring.datasource.password=${TEST_DB_PASSWORD}",
    "medicare.jwt.secret=${TEST_JWT_SECRET}",
    "spring.flyway.enabled=false",
    "spring.jpa.hibernate.ddl-auto=validate"
})
@ContextConfiguration(initializers = IsolatedMySqlInitializer.class)
@Execution(ExecutionMode.SAME_THREAD)
class AuditWriterIntegrationTest {
    @Autowired AuditWriter writer;
    @MockitoSpyBean AuditContextResolver resolver;
    @Autowired PlatformTransactionManager manager;
    @Autowired UserRepository users;
    @Autowired CategoryRepository categories;
    @Autowired CorrelationIdFilter filter;
    @Autowired JdbcTemplate jdbc;
    @PersistenceContext EntityManager em;

    private TransactionTemplate tx;
    private String previousMdc;
    private Long targetId;

    @BeforeEach
    void prepare() {
        previousMdc = MDC.get(RequestIds.MDC_KEY);
        SecurityContextHolder.clearContext();
        RequestContextHolder.resetRequestAttributes();
        assertOutsideTransaction();
        tx = new TransactionTemplate(manager);
    }

    @AfterEach
    void cleanUp() {
        SecurityContextHolder.clearContext();
        RequestContextHolder.resetRequestAttributes();
        if (previousMdc == null) MDC.remove(RequestIds.MDC_KEY);
        else MDC.put(RequestIds.MDC_KEY, previousMdc);
        assertOutsideTransaction();
    }

    private void assertOutsideTransaction() {
        assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
        assertFalse(TransactionSynchronizationManager.isSynchronizationActive());
    }

    private User account(Role role) {
        String email = UUID.randomUUID() + "@example.test";
        Long id = tx.execute(status -> {
            User user = users.saveAndFlush(new User("Synthetic", email, "disabled-test-fixture"));
            if (role == Role.ADMIN) {
                assertEquals(1, jdbc.update("UPDATE users SET role='ADMIN', version=version+1 " +
                    "WHERE id=? AND email=? AND role='CUSTOMER'", user.id(), email));
            }
            return user.id();
        });
        User principal = users.findById(id).orElseThrow();
        assertEquals(role, principal.role());
        assertTrue(principal.active());
        return principal;
    }

    private void authenticate(User principal) {
        var context = SecurityContextHolder.createEmptyContext();
        var authority = new SimpleGrantedAuthority("ROLE_" + principal.role());
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
            principal, null, List.of(authority)));
        SecurityContextHolder.setContext(context);
    }

    private UUID request(User principal, Consumer<UUID> operation) throws Exception {
        var request = new MockHttpServletRequest();
        var response = new MockHttpServletResponse();
        String clientId = UUID.randomUUID().toString();
        request.addHeader(RequestIds.HEADER, clientId);
        request.addHeader("X-Actor-ID", "-1");
        authenticate(principal);
        var attributes = new ServletRequestAttributes(request, response);
        RequestContextHolder.setRequestAttributes(attributes);
        try {
            filter.doFilter(request, response, (req, res) -> {
                UUID id = RequestIds.get(request).orElseThrow();
                assertNotEquals(clientId, id.toString());
                assertEquals(id.toString(), response.getHeader(RequestIds.HEADER));
                operation.accept(id);
            });
            UUID id = RequestIds.get(request).orElseThrow();
            assertEquals(id.toString(), response.getHeader(RequestIds.HEADER));
            assertNull(MDC.get(RequestIds.MDC_KEY));
            return id;
        } finally {
            SecurityContextHolder.clearContext();
            RequestContextHolder.resetRequestAttributes();
            attributes.requestCompleted();
        }
    }

    private Category insertCategory() {
        Category category = categories.saveAndFlush(new Category("Audit-" + UUID.randomUUID()));
        targetId = category.id();
        assertNotNull(targetId);
        assertEquals(1, categoryCount(targetId));
        return category;
    }

    private Category createAndAudit() {
        Category category = insertCategory();
        writer.recordSuccess(CATEGORY_CREATED, category.id());
        em.flush();
        return category;
    }

    private int categoryCount(Long id) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM categories WHERE id=?", Integer.class, id);
    }

    private int eventCount(UUID requestId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM audit_events WHERE correlation_id=?",
            Integer.class, requestId.toString());
    }

    // Outside a transaction the isolated AbstractDataSource opens a fresh connection per JDBC query.
    private void assertRolledBack(UUID id) {
        assertOutsideTransaction();
        assertNotNull(targetId);
        assertEquals(0, categoryCount(targetId));
        assertEquals(0, eventCount(id));
    }

    private void assertCommitted(UUID id, User principal, Long categoryId, String... actions) {
        assertOutsideTransaction();
        assertEquals(1, categoryCount(categoryId));
        var actual = jdbc.query("SELECT * FROM audit_events WHERE correlation_id=? ORDER BY created_at, id",
            (rs, row) -> {
                assertTrue(rs.getLong("id") > 0);
                assertNotNull(rs.getTimestamp("created_at"));
                assertEquals(principal.id().longValue(), rs.getLong("actor_id"));
                assertEquals("CATEGORY", rs.getString("target_type"));
                assertEquals(categoryId.longValue(), rs.getLong("target_id"));
                assertEquals("SUCCESS", rs.getString("outcome"));
                assertEquals(id.toString(), rs.getString("correlation_id"));
                return rs.getString("action");
            }, id.toString());
        assertEquals(List.of(actions), actual);
    }

    @Test
    void writerIsProxiedAndRejectsCallsWithoutTransaction() throws Exception {
        assertTrue(AopUtils.isAopProxy(writer));
        User admin = account(Role.ADMIN);
        tx.executeWithoutResult(status -> insertCategory());
        request(admin, id -> {
            assertOutsideTransaction();
            assertThrows(IllegalTransactionStateException.class,
                () -> writer.recordSuccess(CATEGORY_CREATED, targetId));
            assertEquals(0, eventCount(id));
        });
    }

    @Test
    void commitsBusinessAndAuditTogetherIgnoringClientHeaders() throws Exception {
        User admin = account(Role.ADMIN);
        UUID requestId = request(admin, id -> tx.executeWithoutResult(status -> {
            assertTrue(TransactionSynchronizationManager.isActualTransactionActive());
            assertFalse(TransactionSynchronizationManager.isCurrentTransactionReadOnly());
            createAndAudit();
            assertEquals(1, eventCount(id));
        }));
        assertCommitted(requestId, admin, targetId, "CATEGORY_CREATED");
    }

    @Test
    void rejectsReadOnlyTransaction() throws Exception {
        User admin = account(Role.ADMIN);
        tx.executeWithoutResult(status -> insertCategory());
        var readOnly = new TransactionTemplate(manager);
        readOnly.setReadOnly(true);
        request(admin, id -> {
            var failure = assertThrows(ApiException.class, () -> readOnly.executeWithoutResult(status -> {
                assertTrue(TransactionSynchronizationManager.isActualTransactionActive());
                assertTrue(TransactionSynchronizationManager.isCurrentTransactionReadOnly());
                writer.recordSuccess(CATEGORY_CREATED, targetId);
            }));
            assertEquals(INTERNAL_SERVER_ERROR, failure.errorCode());
            assertOutsideTransaction();
            assertEquals(0, eventCount(id));
        });
    }

    @Test
    void businessFailureRollsBackFlushedCategoryAndAudit() throws Exception {
        request(account(Role.ADMIN), id -> {
            var failure = new IllegalStateException("Synthetic business failure");
            assertSame(failure, assertThrows(IllegalStateException.class, () -> tx.executeWithoutResult(status -> {
                createAndAudit();
                assertEquals(1, eventCount(id));
                throw failure;
            })));
            assertRolledBack(id);
        });
    }

    @Test
    void rollbackOnlyDiscardsBothRecords() throws Exception {
        request(account(Role.ADMIN), id -> {
            tx.executeWithoutResult(status -> {
                createAndAudit();
                assertEquals(1, eventCount(id));
                status.setRollbackOnly();
            });
            assertRolledBack(id);
        });
    }

    @Test
    void actorForeignKeyFailureRollsBackBusinessInsert() throws Exception {
        request(account(Role.ADMIN), id -> {
            assertFalse(users.existsById(-1L));
            // Only this test bypasses the account lookup. Spring resets the spy after each test.
            doReturn(new AuditContext(-1L, id)).when(resolver).resolveCurrentAdmin();
            var failure = assertThrows(RuntimeException.class,
                () -> tx.executeWithoutResult(status -> createAndAudit()));
            assertRolledBack(id);
            Throwable cause = failure;
            while (cause != null && !(cause instanceof SQLException)) {
                cause = cause.getCause();
            }
            var sql = assertInstanceOf(SQLIntegrityConstraintViolationException.class, cause);
            assertEquals("23000", sql.getSQLState());
            assertTrue(sql.getErrorCode() == 1216 || sql.getErrorCode() == 1452,
                "Unexpected foreign-key error " + sql.getErrorCode());
        });
    }

    @Test
    void multipleEventsShareOneRequest() throws Exception {
        User admin = account(Role.ADMIN);
        UUID id = request(admin, ignored -> tx.executeWithoutResult(status -> {
            Category category = createAndAudit();
            category.rename("Renamed-" + UUID.randomUUID());
            writer.recordSuccess(CATEGORY_RENAMED, category.id());
        }));
        assertCommitted(id, admin, targetId, "CATEGORY_CREATED", "CATEGORY_RENAMED");
    }

    @Test
    void sequentialRequestsKeepActorsAndIdsSeparate() throws Exception {
        User first = account(Role.ADMIN);
        User second = account(Role.ADMIN);
        assertNotEquals(first.id(), second.id());
        UUID a = request(first, id -> tx.executeWithoutResult(status -> createAndAudit()));
        Long firstTarget = targetId;
        assertNull(SecurityContextHolder.getContext().getAuthentication());
        assertNull(RequestContextHolder.getRequestAttributes());
        UUID b = request(second, id -> tx.executeWithoutResult(status -> createAndAudit()));
        assertNotEquals(a, b);
        assertCommitted(a, first, firstTarget, "CATEGORY_CREATED");
        assertCommitted(b, second, targetId, "CATEGORY_CREATED");
    }

    @ParameterizedTest
    @CsvSource({"CUSTOMER, FORBIDDEN", "INACTIVE, UNAUTHORIZED", "DEMOTED, FORBIDDEN", "STALE, UNAUTHORIZED"})
    void rejectedIdentityRollsBackBusinessInsert(String scenario, ApiErrorCode expected) throws Exception {
        User principal = account(scenario.equals("CUSTOMER") ? Role.CUSTOMER : Role.ADMIN);
        // Isolate the role check from the version check using separate committed fixture changes.
        if (principal.role() == Role.ADMIN) {
            String update = switch (scenario) {
                case "INACTIVE" -> "UPDATE users SET active=false WHERE id=? AND email=?";
                case "DEMOTED" -> "UPDATE users SET role='CUSTOMER' WHERE id=? AND email=?";
                case "STALE" -> "UPDATE users SET version=version+1 WHERE id=? AND email=?";
                default -> throw new IllegalArgumentException(scenario);
            };
            tx.executeWithoutResult(status ->
                assertEquals(1, jdbc.update(update, principal.id(), principal.email())));
        }
        request(principal, id -> {
            var failure = assertThrows(ApiException.class,
                () -> tx.executeWithoutResult(status -> createAndAudit()));
            assertEquals(expected, failure.errorCode());
            assertRolledBack(id);
        });
    }

    @Test
    void missingRequestContextRollsBackBusinessInsert() {
        User admin = account(Role.ADMIN);
        authenticate(admin);
        assertNull(RequestContextHolder.getRequestAttributes());
        var failure = assertThrows(ApiException.class,
            () -> tx.executeWithoutResult(status -> createAndAudit()));
        assertEquals(INTERNAL_SERVER_ERROR, failure.errorCode());
        assertOutsideTransaction();
        assertNotNull(targetId);
        assertEquals(0, categoryCount(targetId));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM audit_events WHERE actor_id=?",
            Integer.class, admin.id()));
    }
}
