
package com.medicare.cart.domain;

import com.medicare.auth.domain.User;
import com.medicare.catalog.domain.Medicine;
import jakarta.persistence.*;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

import org.hibernate.annotations.CreationTimestamp;

@Entity
@Table(
        name = "carts",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_carts_customer",
                columnNames = "customer_id"
        )
)
public class Cart {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "customer_id",
            nullable = false,
            unique = true,
            foreignKey = @ForeignKey(name = "fk_carts_customer")
    )
    private User customer;

    @Version
    @Column(nullable = false)
    private long version;

    @OneToMany(
            mappedBy = "cart",
            cascade = CascadeType.ALL,
            orphanRemoval = true
    )
    @OrderBy("id ASC")
    private List<CartItem> items = new ArrayList<>();

    @CreationTimestamp
    @Column(
            name = "created_at",
            nullable = false,
            updatable = false
    )
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Cart() {
    }

    public Cart(User customer) {
        this.customer = customer;
        this.updatedAt = Instant.now()
                .truncatedTo(ChronoUnit.MICROS);
    }

    public Long id() {
        return id;
    }

    public User customer() {
        return customer;
    }

    public long version() {
        return version;
    }

    public List<CartItem> items() {
        return List.copyOf(items);
    }

    public CartItem findItem(Long medicineId) {
        return items.stream()
                .filter(item ->
                        item.medicine().id().equals(medicineId))
                .findFirst()
                .orElse(null);
    }

    public CartItem addItem(Medicine medicine, int quantity) {

        CartItem item = findItem(medicine.id());

        if (item == null) {

            item = new CartItem(this, medicine, quantity);
            items.add(item);
            markChanged();

        } else if (item.quantity() != quantity) {

            item.setQuantity(quantity);
            markChanged();
        }

        return item;
    }

    public boolean removeItem(Long medicineId) {

        CartItem item = findItem(medicineId);

        if (item == null) {
            return false;
        }

        items.remove(item);
        item.detach();
        markChanged();

        return true;
    }

    private void markChanged() {

        Instant now = Instant.now()
                .truncatedTo(ChronoUnit.MICROS);

        updatedAt = now.isAfter(updatedAt)
                ? now
                : updatedAt.plus(1, ChronoUnit.MICROS);
    }
}
