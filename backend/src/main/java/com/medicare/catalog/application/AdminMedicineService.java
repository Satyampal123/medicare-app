package com.medicare.catalog.application;

import com.medicare.catalog.api.AdminMedicineDtos.Response;
import com.medicare.catalog.domain.Medicine;
import com.medicare.catalog.persistence.MedicineRepository;
import com.medicare.common.api.PageResponse;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminMedicineService {
    private static final int LOW_STOCK_LIMIT = 10;
    private final MedicineRepository medicines;

    public AdminMedicineService(MedicineRepository medicines) {
        this.medicines = medicines;
    }

    @Transactional(readOnly = true)
    public PageResponse<Response> list(int page, int size, String term, Long categoryId,
                                       Boolean active, Boolean lowStock) {
        var matches = MedicineSpecifications.matching(term, categoryId);
        if (active != null) {
            matches = matches.and((root, query, cb) -> cb.equal(root.get("active"), active));
        }
        if (lowStock != null) {
            matches = matches.and((root, query, cb) -> {
                var low = cb.and(cb.isTrue(root.get("active")), cb.le(root.get("stock"), LOW_STOCK_LIMIT));
                return lowStock ? low : cb.not(low);
            });
        }
        var request = PageRequest.of(page, size, Sort.by("name", "id"));
        return PageResponse.from(medicines.findAll(matches, request).map(AdminMedicineService::response));
    }

    private static Response response(Medicine medicine) {
        var category = medicine.category();
        return new Response(medicine.id(), category.id(), category.name(), medicine.sku(), medicine.name(),
                medicine.manufacturer(), medicine.pack(), medicine.description(), null,
                medicine.price().setScale(2).toPlainString(), medicine.stock(), medicine.requiresPrescription(),
                medicine.active(), medicine.version());
    }
}
