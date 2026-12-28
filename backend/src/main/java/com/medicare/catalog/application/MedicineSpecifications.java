package com.medicare.catalog.application;

import com.medicare.catalog.domain.Medicine;
import java.util.Locale;
import org.springframework.data.jpa.domain.Specification;

final class MedicineSpecifications {
    private MedicineSpecifications() {}

    static Specification<Medicine> matching(String term, Long categoryId) {
        return (root, query, builder) -> {
            // Fetch the lazy category once for the page, never for its count query.
            if (query.getResultType() == Medicine.class) root.fetch("category");
            var predicate = builder.conjunction();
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
    }
}
