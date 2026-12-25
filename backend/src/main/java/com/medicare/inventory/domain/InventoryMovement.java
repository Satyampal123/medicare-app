package com.medicare.inventory.domain;

import com.medicare.auth.domain.User;
import com.medicare.catalog.domain.Medicine;
import jakarta.persistence.*;
import java.sql.Types;
import java.time.Instant;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;

@Entity
@Immutable
@Table(name = "inventory_movements")
public class InventoryMovement {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "medicine_id", nullable = false)
    private Medicine medicine;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "actor_id", nullable = false)
    private User actor;

    @JdbcTypeCode(Types.VARCHAR)
    @Column(nullable = false, length = 32)
    private String kind;

    @Column(nullable = false)
    private int delta;

    @Column(nullable = false)
    private int balance;

    @Column(nullable = false, length = 300)
    private String reason;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected InventoryMovement() {}

    public InventoryMovement(Medicine medicine, User actor, String kind, int delta, int balance, String reason) {
        if (medicine == null || actor == null) {
            throw new IllegalArgumentException("Medicine and actor are required");
        }
        if (!"ADJUSTMENT".equals(kind)) {
            throw new IllegalArgumentException("Only ADJUSTMENT is supported");
        }
        if (delta == 0) {
            throw new IllegalArgumentException("Delta must be nonzero");
        }
        if (balance < 0) {
            throw new IllegalArgumentException("Balance cannot be negative");
        }
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("Reason is required");
        }
        String trimmed = reason.strip();
        if (trimmed.codePointCount(0, trimmed.length()) > 300) {
            throw new IllegalArgumentException("Reason exceeds 300 characters");
        }
        this.medicine = medicine;
        this.actor = actor;
        this.kind = kind;
        this.delta = delta;
        this.balance = balance;
        this.reason = trimmed;
    }

    public Long id() { return id; }
    public Medicine medicine() { return medicine; }
    public User actor() { return actor; }
    public String kind() { return kind; }
    public int delta() { return delta; }
    public int balance() { return balance; }
    public String reason() { return reason; }
    public Instant createdAt() { return createdAt; }
}
