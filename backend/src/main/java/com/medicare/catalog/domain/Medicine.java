package com.medicare.catalog.domain;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

@Entity
@Table(name = "medicines", uniqueConstraints = @UniqueConstraint(
        name = "uk_medicines_sku", columnNames = "sku"))
public class Medicine {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_medicines_category"))
    private Category category;

    @Column(nullable = false, length = 64, updatable = false)
    private String sku;

    @Column(nullable = false, length = 160)
    private String name;

    @Column(nullable = false, length = 160)
    private String manufacturer;

    @Column(nullable = false, length = 100)
    private String pack;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String description;

    @Column(name = "image_key", length = 255)
    private String imageKey;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal price;

    @Column(nullable = false)
    private int stock;

    @Column(name = "requires_prescription", nullable = false)
    private boolean requiresPrescription;

    @Column(nullable = false)
    private boolean active = true;

    @Version @Column(nullable = false)
    private long version;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Medicine() {}

    public Medicine(Category category, String sku, String name, String manufacturer, String pack,
                    String description, String imageKey, BigDecimal price, boolean requiresPrescription) {
        this.sku = required(sku, "SKU", 64);
        updateDetails(category, name, manufacturer, pack, description, imageKey, price, requiresPrescription);
    }

    public void updateDetails(Category category, String name, String manufacturer, String pack,
                              String description, String imageKey, BigDecimal price, boolean requiresPrescription) {
        if (category == null) {
            throw new IllegalArgumentException("Category is required");
        }
        String validName = required(name, "Name", 160);
        String validManufacturer = required(manufacturer, "Manufacturer", 160);
        String validPack = required(pack, "Pack", 100);
        String validDescription = validDescription(description);
        String validKey = imageKey == null ? null : required(imageKey, "Image key", 255);
        BigDecimal validPrice = validPrice(price);

        this.category = category;
        this.name = validName;
        this.manufacturer = validManufacturer;
        this.pack = validPack;
        this.description = validDescription;
        this.imageKey = validKey;
        this.price = validPrice;
        this.requiresPrescription = requiresPrescription;
    }

    /** Null means omitted. Validate the entire patch before changing the managed instance. */
    public void patchDetails(Category category, String name, String manufacturer, String pack,
                             String description, BigDecimal price, Boolean requiresPrescription) {
        String validName = name == null ? null : required(name, "Name", 160);
        String validManufacturer = manufacturer == null ? null : required(manufacturer, "Manufacturer", 160);
        String validPack = pack == null ? null : required(pack, "Pack", 100);
        String validDescription = description == null ? null : validDescription(description);
        BigDecimal validPrice = price == null ? null : validPrice(price);

        if (category != null) this.category = category;
        if (name != null) this.name = validName;
        if (manufacturer != null) this.manufacturer = validManufacturer;
        if (pack != null) this.pack = validPack;
        if (description != null) this.description = validDescription;
        if (price != null) this.price = validPrice;
        if (requiresPrescription != null) this.requiresPrescription = requiresPrescription;
    }

    private static String validDescription(String description) {
        String validDescription = required(description, "Description", 65535);
        if (validDescription.getBytes(StandardCharsets.UTF_8).length > 65535) {
            throw new IllegalArgumentException("Description exceeds the MySQL TEXT byte limit");
        }
        return validDescription;
    }

    private static BigDecimal validPrice(BigDecimal price) {
        if (price == null || price.signum() <= 0 || price.scale() > 2
                || price.compareTo(new BigDecimal("9999999999.99")) > 0) {
            throw new IllegalArgumentException("Price must be positive and fit DECIMAL(12,2)");
        }
        return price.setScale(2);
    }

    private static String required(String value, String field, int limit) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " is required");
        }
        String trimmed = value.strip();
        if (trimmed.codePointCount(0, trimmed.length()) > limit) {
            throw new IllegalArgumentException(field + " exceeds " + limit + " characters");
        }
        return trimmed;
    }

    public void adjustStock(int delta) {
        long balance = (long) stock + delta;
        if (delta == 0 || balance < 0 || balance > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Invalid stock adjustment");
        }
        stock = (int) balance;
    }

    public void activate() { active = true; }
    public void deactivate() { active = false; }

    public Long id() { return id; }
    public Category category() { return category; }
    public String sku() { return sku; }
    public String name() { return name; }
    public String manufacturer() { return manufacturer; }
    public String pack() { return pack; }
    public String description() { return description; }
    public String imageKey() { return imageKey; }
    public BigDecimal price() { return price; }
    public int stock() { return stock; }
    public boolean requiresPrescription() { return requiresPrescription; }
    public boolean active() { return active; }
    public long version() { return version; }
    public Instant createdAt() { return createdAt; }
    public Instant updatedAt() { return updatedAt; }
}
