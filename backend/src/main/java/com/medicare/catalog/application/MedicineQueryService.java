package com.medicare.catalog.application;

import com.medicare.catalog.api.MedicineDtos.Summary;
import com.medicare.catalog.domain.Medicine;
import com.medicare.catalog.persistence.MedicineRepository;
import com.medicare.common.api.PageResponse;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MedicineQueryService {
    private final MedicineRepository medicines;

    public MedicineQueryService(MedicineRepository medicines) {
        this.medicines = medicines;
    }

    @Transactional(readOnly = true)
    public PageResponse<Summary> list(int page, int size) {
        var request = PageRequest.of(page, size, Sort.by("name", "id"));
        Specification<Medicine> active = (root, query, builder) -> {
            // Fetch the lazy category once for the page, never for its count query.
            if (query.getResultType() == Medicine.class) root.fetch("category");
            return builder.isTrue(root.get("active"));
        };
        return PageResponse.from(medicines.findAll(active, request).map(medicine ->
                new Summary(medicine.id(), medicine.category().id(), medicine.sku(), medicine.name(),
                        medicine.manufacturer(), medicine.pack(), null, medicine.price().toPlainString(),
                        medicine.stock() > 0, medicine.requiresPrescription())));
    }
}
