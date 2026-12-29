package com.medicare.catalog.application;

import com.medicare.audit.application.AuditWriter;
import com.medicare.audit.domain.AuditAction;
import com.medicare.catalog.api.AdminMedicineDtos.Create;
import com.medicare.catalog.persistence.CategoryRepository;
import com.medicare.common.error.ApiErrorCode;
import com.medicare.common.error.ApiException;
import java.math.BigDecimal;
import org.springframework.transaction.annotation.Isolation;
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

    private final CategoryRepository categories;
    private final AuditWriter audit;

    public AdminMedicineService(MedicineRepository medicines, CategoryRepository categories, AuditWriter audit) {
        this.medicines = medicines;
        this.categories = categories;
        this.audit = audit;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Response create(Create request) {
        // Serialize the first active reference with category deactivation.
        var category = categories.findByIdForUpdate(request.categoryId())
                .orElseThrow(() -> new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND));
        if (!category.active()) throw new ApiException(ApiErrorCode.RESOURCE_CONFLICT);
        var medicine = new Medicine(category, request.sku(), request.name(), request.manufacturer(),
                request.pack(), request.description(), null, new BigDecimal(request.price()), request.requiresPrescription());
        var saved = medicines.saveAndFlush(medicine);
        audit.recordSuccess(AuditAction.MEDICINE_CREATED, saved.id());
        return response(saved);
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
