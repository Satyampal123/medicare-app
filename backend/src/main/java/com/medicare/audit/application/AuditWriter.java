package com.medicare.audit.application;

import com.medicare.audit.domain.AuditAction;
import com.medicare.audit.domain.AuditEvent;
import com.medicare.auth.domain.User;
import com.medicare.common.error.ApiErrorCode;
import com.medicare.common.error.ApiException;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Component
public class AuditWriter {
    private final AuditContextResolver resolver;
    private final EntityManager entityManager;

    public AuditWriter(AuditContextResolver resolver, EntityManager entityManager) {
        this.resolver = resolver;
        this.entityManager = entityManager;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void recordSuccess(AuditAction action, Long targetId) {
        if (action == null || targetId == null || targetId <= 0
                || TransactionSynchronizationManager.isCurrentTransactionReadOnly()) {
            throw new ApiException(ApiErrorCode.INTERNAL_SERVER_ERROR);
        }

        var context = resolver.resolveCurrentAdmin();
        User actor = entityManager.getReference(User.class, context.actorId());
        var event = new AuditEvent(actor, action.code(), action.targetType(), targetId,
            "SUCCESS", context.requestId().toString());
        entityManager.persist(event);
    }
}
