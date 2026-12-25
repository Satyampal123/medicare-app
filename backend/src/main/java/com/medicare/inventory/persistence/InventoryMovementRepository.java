package com.medicare.inventory.persistence;

import com.medicare.inventory.domain.InventoryMovement;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

/** Append and read only. Inherited delete and bulk mutation operations must not be used. */
public interface InventoryMovementRepository extends JpaRepository<InventoryMovement, Long> {
    Page<InventoryMovement> findByMedicineIdOrderByCreatedAtDescIdDesc(Long medicineId, Pageable pageable);
}
