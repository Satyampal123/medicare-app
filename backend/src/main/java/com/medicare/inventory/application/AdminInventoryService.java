package com.medicare.inventory.application;

import com.medicare.audit.application.AuditContextResolver;
import com.medicare.audit.application.AuditWriter;
import com.medicare.audit.domain.AuditAction;
import com.medicare.auth.domain.User;
import com.medicare.catalog.persistence.MedicineRepository;
import com.medicare.common.error.ApiErrorCode;
import com.medicare.common.error.ApiException;
import com.medicare.inventory.api.AdminInventoryDtos.Adjustment;
import com.medicare.inventory.api.AdminInventoryDtos.Movement;
import com.medicare.inventory.api.AdminInventoryDtos.Response;
import com.medicare.inventory.domain.InventoryMovement;
import com.medicare.inventory.persistence.InventoryMovementRepository;
import com.medicare.common.api.PageResponse;
import org.springframework.data.domain.PageRequest;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminInventoryService {
    private final MedicineRepository medicines;
    private final InventoryMovementRepository movements;
    private final AuditContextResolver resolver;
    private final EntityManager entities;
    private final AuditWriter audit;

    public AdminInventoryService(MedicineRepository medicines, InventoryMovementRepository movements,
                                 AuditContextResolver resolver, EntityManager entities, AuditWriter audit) {
        this.medicines = medicines;
        this.movements = movements;
        this.resolver = resolver;
        this.entities = entities;
        this.audit = audit;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PageResponse<Movement> history(long medicineId, int page, int size) {
        if (!medicines.existsById(medicineId)) {
            throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
        }
        var result = movements.findByMedicineIdOrderByCreatedAtDescIdDesc(medicineId, PageRequest.of(page, size));
        var identifiers = entities.getEntityManagerFactory().getPersistenceUnitUtil();
        return PageResponse.from(result.map(row -> new Movement(row.id(), medicineId, row.kind(),
                row.delta(), row.balance(), row.reason(), (Long) identifiers.getIdentifier(row.actor()), row.createdAt())));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Response adjust(long id, Adjustment request) {
        var medicine = medicines.findByIdForUpdate(id)
                .orElseThrow(() -> new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND));
        if (medicine.version() != request.version()) throw new ApiException(ApiErrorCode.VERSION_CONFLICT);
        int delta = request.delta();
        long balance = (long) medicine.stock() + delta;
        if (medicine.version() == Long.MAX_VALUE || balance < 0 || balance > Integer.MAX_VALUE) {
            throw new ApiException(ApiErrorCode.RESOURCE_CONFLICT);
        }

        long actorId = resolver.resolveCurrentAdmin().actorId();
        var actor = entities.getReference(User.class, actorId);
        medicine.adjustStock(delta);
        medicines.flush();
        var movement = movements.saveAndFlush(new InventoryMovement(
                medicine, actor, "ADJUSTMENT", delta, medicine.stock(), request.reason()));
        audit.recordSuccess(delta > 0 ? AuditAction.STOCK_INCREASED : AuditAction.STOCK_DECREASED, id);

        // Read back the database timestamp at the precision stored by MySQL DATETIME(6).
        Instant createdAt = entities.createQuery(
                "select m.createdAt from InventoryMovement m where m.id = :id", Instant.class)
                .setParameter("id", movement.id()).getSingleResult();
        return new Response(new Movement(movement.id(), id, movement.kind(), movement.delta(),
                movement.balance(), movement.reason(), actorId, createdAt), medicine.stock(), medicine.version());
    }
}
