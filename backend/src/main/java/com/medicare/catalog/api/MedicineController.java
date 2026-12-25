package com.medicare.catalog.api;

import com.medicare.catalog.api.MedicineDtos.Summary;
import com.medicare.catalog.application.MedicineQueryService;
import com.medicare.common.api.PageResponse;
import com.medicare.common.api.Pagination;
import com.medicare.common.error.ApiErrorCode;
import com.medicare.common.error.ApiException;
import java.util.TreeMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class MedicineController {
    private final MedicineQueryService medicines;

    public MedicineController(MedicineQueryService medicines) {
        this.medicines = medicines;
    }

    @GetMapping("/api/v1/medicines")
    public PageResponse<Summary> list(@RequestParam(required = false) String page,
                                      @RequestParam(required = false) String size,
                                      @RequestParam(required = false) String q,
                                      @RequestParam(required = false) String categoryId) {
        var errors = new TreeMap<String, String>();
        if (q != null) errors.put("q", "Unsupported parameter");
        if (categoryId != null) errors.put("categoryId", "Unsupported parameter");
        if (!errors.isEmpty()) throw new ApiException(ApiErrorCode.INVALID_INPUT, errors);

        var pagination = Pagination.parse(page, size);
        return medicines.list(pagination.page(), pagination.size());
    }
}
