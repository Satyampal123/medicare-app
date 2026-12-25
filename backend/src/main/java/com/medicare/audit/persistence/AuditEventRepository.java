package com.medicare.audit.persistence;

import com.medicare.audit.domain.AuditEvent;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.Repository;

/** Read-only audit queries. New events are inserted separately with EntityManager.persist(). */
public interface AuditEventRepository extends Repository<AuditEvent, Long> {
    Optional<AuditEvent> findById(Long id);
    boolean existsById(Long id);
    Page<AuditEvent> findByActorId(Long actorId, Pageable pageable);
    Page<AuditEvent> findByCorrelationId(String correlationId, Pageable pageable);
    Page<AuditEvent> findByTargetTypeAndTargetId(String targetType, Long targetId, Pageable pageable);
}
