package com.medicare.audit.application;

import static com.medicare.common.error.ApiErrorCode.*;

import com.medicare.auth.domain.Role;
import com.medicare.auth.domain.User;
import com.medicare.auth.persistence.UserRepository;
import com.medicare.common.error.ApiException;
import com.medicare.common.request.RequestIds;
import java.util.UUID;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

@Component
public class AuditContextResolver {
    private final UserRepository users;

    public AuditContextResolver(UserRepository users) {
        this.users = users;
    }

    public record AuditContext(long actorId, UUID requestId) {}

    public AuditContext resolveCurrentAdmin() {
        User principal = authenticatedAdmin();
        verifyAccount(principal);
        return new AuditContext(principal.id(), requestId());
    }

    private User authenticatedAdmin() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || authentication instanceof AnonymousAuthenticationToken
                || !authentication.isAuthenticated()
                || !(authentication.getPrincipal() instanceof User user)
                || user.id() == null || user.id() <= 0 || !user.active()) {
            throw new ApiException(UNAUTHORIZED);
        }
        if (user.role() != Role.ADMIN || authentication.getAuthorities().stream()
                .noneMatch(authority -> "ROLE_ADMIN".equals(authority.getAuthority()))) {
            throw new ApiException(FORBIDDEN);
        }
        return user;
    }

    private void verifyAccount(User principal) {
        User account = users.findById(principal.id())
            .orElseThrow(() -> new ApiException(UNAUTHORIZED));
        if (!principal.id().equals(account.id()) || !account.active()
                || account.version() != principal.version()) {
            throw new ApiException(UNAUTHORIZED);
        }
        if (account.role() != Role.ADMIN) {
            throw new ApiException(FORBIDDEN);
        }
    }

    private UUID requestId() {
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes)) {
            throw new ApiException(INTERNAL_SERVER_ERROR);
        }
        return RequestIds.get(attributes.getRequest())
            .filter(id -> id.version() == 4 && id.variant() == 2)
            .orElseThrow(() -> new ApiException(INTERNAL_SERVER_ERROR));
    }
}
