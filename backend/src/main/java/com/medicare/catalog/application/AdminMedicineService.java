package com.medicare.catalog.application;

import com.medicare.audit.application.AuditWriter;
import com.medicare.audit.domain.AuditAction;
import com.medicare.catalog.api.AdminMedicineDtos.Create;
import com.medicare.catalog.api.AdminMedicineDtos.Update;
import com.medicare.catalog.domain.Category;
import org.hibernate.proxy.HibernateProxy;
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

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Response update(long id, Update patch) {
        var medicine = medicines.findByIdForUpdate(id)
                .orElseThrow(() -> new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND));
        if (medicine.version() != patch.version()) throw new ApiException(ApiErrorCode.VERSION_CONFLICT);

        // Reading id() on a field-access proxy can load the category before the locking query.
        var current = medicine.category();
        var proxy = HibernateProxy.extractLazyInitializer(current);
        long sourceId = proxy == null ? current.id() : (Long) proxy.getInternalIdentifier();
        boolean move = patch.categoryId() != null && patch.categoryId() != sourceId;
        boolean active = patch.active() == null ? medicine.active() : patch.active();
        Category target = null;
        if (move || active) {
            target = categories.findByIdForUpdate(move ? patch.categoryId() : sourceId)
                    .orElseThrow(() -> new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND));
            if (!target.active()) throw new ApiException(ApiErrorCode.RESOURCE_CONFLICT);
        }

        boolean metadata = move || changed(patch.name(), medicine.name())
                || changed(patch.manufacturer(), medicine.manufacturer())
                || changed(patch.pack(), medicine.pack()) || changed(patch.description(), medicine.description())
                || changed(patch.requiresPrescription(), medicine.requiresPrescription());
        BigDecimal price = patch.price() == null ? null : new BigDecimal(patch.price());
        boolean repriced = price != null && price.compareTo(medicine.price()) != 0;
        boolean toggled = active != medicine.active();
        if (!metadata && !repriced && !toggled) return response(medicine);

        if (metadata || repriced) {
            medicine.patchDetails(move ? target : null, patch.name(), patch.manufacturer(), patch.pack(),
                    patch.description(), price, patch.requiresPrescription());
        }
        if (toggled) {
            if (active) medicine.activate();
            else medicine.deactivate();
        }
        medicines.flush();
        if (metadata) audit.recordSuccess(AuditAction.MEDICINE_METADATA_UPDATED, id);
        if (repriced) audit.recordSuccess(AuditAction.MEDICINE_PRICE_CHANGED, id);
        if (toggled) audit.recordSuccess(active ? AuditAction.MEDICINE_ACTIVATED : AuditAction.MEDICINE_DEACTIVATED, id);
        return response(medicine);
    }

    private static boolean changed(Object supplied, Object stored) {
        return supplied != null && !supplied.equals(stored);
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
