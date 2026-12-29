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
import com.medicare.catalog.api.MedicineDtos.Detail;
import com.medicare.common.error.ApiErrorCode;
import com.medicare.common.error.ApiException;

@Service
public class MedicineQueryService {

    private final MedicineRepository medicines;

    public MedicineQueryService(MedicineRepository medicines) {
        this.medicines = medicines;
    }

    @Transactional(readOnly = true)
    public PageResponse<Summary> list(int page, int size) {
        return list(page, size, null, null);
    }

    @Transactional(readOnly = true)
    public PageResponse<Summary> list(
            int page,
            int size,
            String q,
            Long categoryId) {

        var request = PageRequest.of(
                page,
                size,
                Sort.by("name", "id")
        );

        Specification<Medicine> specification = (root, query, builder) -> {

            if (query.getResultType() == Medicine.class) {
                root.fetch("category");
            }

            var predicate = builder.isTrue(root.get("active"));

            if (q != null && !q.isBlank()) {

                // Convert the search keyword to lowercase
                // and escape special SQL LIKE characters.
                String escaped = q.toLowerCase(Locale.ROOT)
                        .replace("\\", "\\\\")
                        .replace("%", "\\%")
                        .replace("_", "\\_");

                // Add wildcards around the escaped search keyword
                // to support substring matching.
                String pattern = "%" + escaped + "%";

                // Search by medicine name.
                var nameMatch = builder.like(
                        builder.lower(root.get("name")),
                        pattern,
                        '\\'
                );

                // Search by manufacturer name.
                var manufacturerMatch = builder.like(
                        builder.lower(root.get("manufacturer")),
                        pattern,
                        '\\'
                );

                // Match name OR manufacturer while preserving
                // the existing active-medicine condition.
                predicate = builder.and(
                        predicate,
                        builder.or(nameMatch, manufacturerMatch)
                );
            }

            if (categoryId != null) {
                predicate = builder.and(
                        predicate,
                        builder.equal(
                                root.get("category").get("id"),
                                categoryId
                        )
                );
            }

            return predicate;
        };

        return PageResponse.from(
                medicines.findAll(specification, request)
                        .map(medicine -> new Summary(
                                medicine.id(),
                                medicine.category().id(),
                                medicine.sku(),
                                medicine.name(),
                                medicine.manufacturer(),
                                medicine.pack(),
                                null,
                                medicine.price().toPlainString(),
                                medicine.stock() > 0,
                                medicine.requiresPrescription()
                        ))
        );
    }

    @Transactional(readOnly = true)
    public Detail getById(long id) {

        Medicine medicine = medicines.findById(id)
                .filter(Medicine::active)
                .orElseThrow(() ->
                        new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND)
                );

        return new Detail(
                medicine.id(),
                medicine.category().id(),
                medicine.sku(),
                medicine.name(),
                medicine.manufacturer(),
                medicine.pack(),
                medicine.description(),
                null,
                medicine.price().toPlainString(),
                medicine.stock() > 0,
                medicine.requiresPrescription()
        );
    }
}