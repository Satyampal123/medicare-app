package com.medicare.audit.domain;

/** Constant names are persisted audit codes and must remain stable. */
public enum AuditAction {
    CATEGORY_CREATED("CATEGORY"),
    CATEGORY_RENAMED("CATEGORY"),
    CATEGORY_ACTIVATED("CATEGORY"),
    CATEGORY_DEACTIVATED("CATEGORY"),

    MEDICINE_CREATED("MEDICINE"),
    MEDICINE_METADATA_UPDATED("MEDICINE"),
    MEDICINE_PRICE_CHANGED("MEDICINE"),
    MEDICINE_ACTIVATED("MEDICINE"),
    MEDICINE_DEACTIVATED("MEDICINE"),

    STOCK_INCREASED("MEDICINE"),
    STOCK_DECREASED("MEDICINE");

    private final String targetType;

    AuditAction(String targetType) {
        this.targetType = targetType;
    }

    public String code() { return name(); }
    public String targetType() { return targetType; }
}
