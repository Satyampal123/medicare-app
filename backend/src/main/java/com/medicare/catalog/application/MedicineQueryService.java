package com.medicare.catalog.application;

import com.medicare.catalog.api.MedicineDtos.Summary;
import com.medicare.catalog.domain.Medicine;
import com.medicare.catalog.persistence.MedicineRepository;
import com.medicare.common.api.PageResponse;
import java.util.Locale;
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
    public PageResponse<Summary> list(int page, int size, String term, Long categoryId) {
        var request = PageRequest.of(page, size, Sort.by("name", "id"));
        Specification<Medicine> matches = (root, query, builder) -> {
            // Fetch the lazy category once for the page, never for its count query.
            if (query.getResultType() == Medicine.class) root.fetch("category");
            var predicate = builder.isTrue(root.get("active"));
            if (categoryId != null) {
                predicate = builder.and(predicate, builder.equal(root.get("category").get("id"), categoryId));
            }
            if (term != null) {
                // LOCATE treats percent and underscore as literal search characters.
                String text = term.toLowerCase(Locale.ROOT);
                predicate = builder.and(predicate, builder.or(
                        builder.gt(builder.locate(builder.lower(root.get("name")), text), 0),
                        builder.gt(builder.locate(builder.lower(root.get("manufacturer")), text), 0)));
            }
            return predicate;
        };
        return PageResponse.from(medicines.findAll(matches, request).map(medicine ->
                new Summary(medicine.id(), medicine.category().id(), medicine.sku(), medicine.name(),
                        medicine.manufacturer(), medicine.pack(), null, medicine.price().toPlainString(),
                        medicine.stock() > 0, medicine.requiresPrescription())));
    }
}
