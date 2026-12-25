package com.medicare.audit.application;

import static com.medicare.common.error.ApiErrorCode.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.medicare.audit.application.AuditContextResolver.AuditContext;
import com.medicare.auth.domain.Role;
import com.medicare.auth.domain.User;
import com.medicare.auth.persistence.UserRepository;
import com.medicare.common.error.ApiErrorCode;
import com.medicare.common.error.ApiException;
import com.medicare.common.request.CorrelationIdFilter;
import com.medicare.common.request.RequestIds;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

class AuditContextResolverTest {
    private final UserRepository users = mock(UserRepository.class);
    private final AuditContextResolver resolver = new AuditContextResolver(users);
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final List<SimpleGrantedAuthority> admin = List.of(new SimpleGrantedAuthority("ROLE_ADMIN"));
    private String previousRequestId;

    @BeforeEach
    void prepare() {
        previousRequestId = MDC.get(RequestIds.MDC_KEY);
        SecurityContextHolder.clearContext();
        bind(request);
    }

    @AfterEach
    void cleanUp() {
        SecurityContextHolder.clearContext();
        RequestContextHolder.resetRequestAttributes();
        if (previousRequestId == null) MDC.remove(RequestIds.MDC_KEY);
        else MDC.put(RequestIds.MDC_KEY, previousRequestId);
    }

    private void bind(MockHttpServletRequest current) {
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(current));
    }

    private User user(Long id, Role role, boolean active, long version) {
        User user = new User("Synthetic", "fixture@example.test", "unused");
        ReflectionTestUtils.setField(user, "id", id);
        ReflectionTestUtils.setField(user, "role", role);
        ReflectionTestUtils.setField(user, "active", active);
        ReflectionTestUtils.setField(user, "version", version);
        return user;
    }

    private void authenticate(Object principal, List<SimpleGrantedAuthority> authorities) {
        SecurityContextHolder.getContext().setAuthentication(
            UsernamePasswordAuthenticationToken.authenticated(principal, null, authorities));
    }

    private void signIn(long id) {
        authenticate(user(id, Role.ADMIN, true, 3), admin);
        when(users.findById(id)).thenReturn(Optional.of(user(id, Role.ADMIN, true, 3)));
    }

    private void rejects(ApiErrorCode expected) {
        ApiException error = assertThrows(ApiException.class, resolver::resolveCurrentAdmin);
        assertEquals(expected, error.errorCode());
        assertEquals(expected.defaultMessage(), error.getMessage());
        assertTrue(error.fieldErrors().isEmpty());
    }

    private UUID generateId(MockHttpServletRequest current) throws Exception {
        var response = new MockHttpServletResponse();
        new CorrelationIdFilter().doFilter(current, response, (req, res) -> {});
        UUID id = RequestIds.get(current).orElseThrow();
        assertEquals(id.toString(), response.getHeader(RequestIds.HEADER));
        return id;
    }

    @Test
    void resolvesMatchingAdminAndRechecksAccountOnEveryCall() throws Exception {
        signIn(7);
        UUID id = generateId(request);
        var context = resolver.resolveCurrentAdmin();
        assertEquals(7, context.actorId());
        assertEquals(id, context.requestId());
        assertEquals(context, resolver.resolveCurrentAdmin());
        verify(users, times(2)).findById(7L);
        verifyNoMoreInteractions(users);
    }

    @Test
    void resultContainsOnlyActorIdAndRequestId() {
        assertTrue(AuditContext.class.isRecord());
        var fields = AuditContext.class.getRecordComponents();
        assertEquals(2, fields.length);
        assertEquals("actorId", fields[0].getName());
        assertEquals(long.class, fields[0].getType());
        assertEquals("requestId", fields[1].getName());
        assertEquals(UUID.class, fields[1].getType());
    }

    @Test
    void rejectsEmptyContext() {
        rejects(UNAUTHORIZED);
        verifyNoInteractions(users);
    }

    @Test
    void rejectsClearedAuthentication() {
        SecurityContextHolder.getContext().setAuthentication(null);
        rejects(UNAUTHORIZED);
    }

    @Test
    void rejectsAnonymousEvenWithAdminPrincipalAndAuthority() {
        SecurityContextHolder.getContext().setAuthentication(
            new AnonymousAuthenticationToken("fixture", user(7L, Role.ADMIN, true, 3), admin));
        rejects(UNAUTHORIZED);
        verifyNoInteractions(users);
    }

    @Test
    void rejectsUnauthenticatedToken() {
        SecurityContextHolder.getContext().setAuthentication(
            UsernamePasswordAuthenticationToken.unauthenticated(user(7L, Role.ADMIN, true, 3), null));
        rejects(UNAUTHORIZED);
    }

    @Test
    void rejectsNullPrincipal() {
        authenticate(null, admin);
        rejects(UNAUTHORIZED);
    }

    @Test
    void rejectsUnexpectedPrincipalType() {
        authenticate("admin", admin);
        rejects(UNAUTHORIZED);
    }

    @ParameterizedTest
    @CsvSource({
        ", ADMIN, true, ROLE_ADMIN, UNAUTHORIZED",
        "0, ADMIN, true, ROLE_ADMIN, UNAUTHORIZED",
        "-1, ADMIN, true, ROLE_ADMIN, UNAUTHORIZED",
        "7, ADMIN, false, ROLE_ADMIN, UNAUTHORIZED",
        "7, CUSTOMER, true, ROLE_CUSTOMER, FORBIDDEN",
        "7, CUSTOMER, true, ROLE_ADMIN, FORBIDDEN",
        "7, ADMIN, true, ROLE_CUSTOMER, FORBIDDEN"
    })
    void rejectsInvalidPrincipalBeforeLookup(Long id, Role role, boolean active,
                                             String authority, ApiErrorCode expected) {
        authenticate(user(id, role, active, 3), List.of(new SimpleGrantedAuthority(authority)));
        rejects(expected);
        verifyNoInteractions(users);
    }

    @Test
    void rejectsMissingAccount() {
        authenticate(user(7L, Role.ADMIN, true, 3), admin);
        when(users.findById(7L)).thenReturn(Optional.empty());
        rejects(UNAUTHORIZED);
        verify(users).findById(7L);
    }

    @ParameterizedTest
    @CsvSource({
        "8, ADMIN, true, 3, UNAUTHORIZED",
        "7, ADMIN, false, 3, UNAUTHORIZED",
        "7, CUSTOMER, true, 3, FORBIDDEN",
        "7, ADMIN, true, 4, UNAUTHORIZED"
    })
    void checksPersistedAccount(long id, Role role, boolean active, long version, ApiErrorCode expected) {
        authenticate(user(7L, Role.ADMIN, true, 3), admin);
        when(users.findById(7L)).thenReturn(Optional.of(user(id, role, active, version)));
        rejects(expected);
        verify(users).findById(7L);
    }

    @Test
    void rejectsMissingRequestContext() {
        signIn(7);
        RequestContextHolder.resetRequestAttributes();
        rejects(INTERNAL_SERVER_ERROR);
    }

    @Test
    void rejectsNonServletContext() {
        signIn(7);
        RequestContextHolder.setRequestAttributes(mock(RequestAttributes.class));
        rejects(INTERNAL_SERVER_ERROR);
    }

    @Test
    void neverReplacesMissingAttributeWithHeaderOrMdc() {
        signIn(7);
        request.addHeader(RequestIds.HEADER, UUID.randomUUID().toString());
        MDC.put(RequestIds.MDC_KEY, UUID.randomUUID().toString());
        rejects(INTERNAL_SERVER_ERROR);
        assertTrue(RequestIds.get(request).isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"string", "00000000-0000-1000-8000-000000000000",
                            "00000000-0000-4000-0000-000000000000"})
    void rejectsIncorrectTypeVersionOrVariant(String value) throws Exception {
        signIn(7);
        UUID original = generateId(request);
        String key = java.util.Collections.list(request.getAttributeNames()).stream()
            .filter(name -> original.equals(request.getAttribute(name))).findFirst().orElseThrow();
        request.setAttribute(key, value.equals("string") ? original.toString() : UUID.fromString(value));
        rejects(INTERNAL_SERVER_ERROR);
    }

    @Test
    void ignoresSpoofedIdentityAndCorrelationInputs() throws Exception {
        signIn(7);
        String spoofed = UUID.randomUUID().toString();
        request.addHeader(RequestIds.HEADER, spoofed);
        request.addHeader("X-Actor-ID", "42");
        request.addHeader("X-Role", "CUSTOMER");
        request.addParameter("actorId", "42");
        request.addParameter("requestId", spoofed);
        request.setContentType("application/json");
        request.setContent("{\"actorId\":42}".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        UUID id = generateId(request);
        MDC.put(RequestIds.MDC_KEY, spoofed);
        assertNotEquals(spoofed, id.toString());
        assertEquals(new AuditContext(7, id), resolver.resolveCurrentAdmin());
        assertEquals(spoofed, MDC.get(RequestIds.MDC_KEY));
    }

    @Test
    void isolatesSequentialRequestsOnSameThread() throws Exception {
        signIn(7);
        UUID first = generateId(request);
        assertEquals(new AuditContext(7, first), resolver.resolveCurrentAdmin());
        var next = new MockHttpServletRequest();
        bind(next);
        signIn(8);
        UUID second = generateId(next);
        assertNotEquals(first, second);
        assertEquals(new AuditContext(8, second), resolver.resolveCurrentAdmin());
    }

    @Test
    void repositoryFailurePropagatesAndFilterCleansUp() throws Exception {
        authenticate(user(7L, Role.ADMIN, true, 3), admin);
        var failure = new IllegalStateException("lookup failed");
        when(users.findById(7L)).thenThrow(failure);
        var filter = new CorrelationIdFilter();
        var response = new MockHttpServletResponse();
        assertSame(failure, assertThrows(IllegalStateException.class, () ->
            filter.doFilter(request, response, (req, res) -> resolver.resolveCurrentAdmin())));
        assertNull(MDC.get(RequestIds.MDC_KEY));
        SecurityContextHolder.clearContext();
        RequestContextHolder.resetRequestAttributes();
        rejects(UNAUTHORIZED);
    }
}
