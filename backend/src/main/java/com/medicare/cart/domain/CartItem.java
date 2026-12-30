package com.medicare.cart.domain;

import com.medicare.catalog.domain.Medicine;
import jakarta.persistence.*;

@Entity
@Table(name = "cart_items", uniqueConstraints = @UniqueConstraint(name = "uk_cart_items_line", columnNames = {"cart_id", "medicine_id"}))
public class CartItem {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "cart_id", nullable = false, foreignKey = @ForeignKey(name = "fk_cart_items_cart"))
    private Cart cart;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "medicine_id", nullable = false, foreignKey = @ForeignKey(name = "fk_cart_items_medicine"))
    private Medicine medicine;

    @Column(nullable = false)
    private int quantity;

    protected CartItem() {}

    CartItem(Cart cart, Medicine medicine, int quantity) {
        this.cart = cart;
        this.medicine = medicine;
        setQuantity(quantity);
    }

    public Long id() { return id; }
    public Cart cart() { return cart; }
    public Medicine medicine() { return medicine; }
    public int quantity() { return quantity; }

    void setQuantity(int quantity) {
        if (quantity < 1 || quantity > 99) throw new IllegalArgumentException("Quantity must be between 1 and 99");
        this.quantity = quantity;
    }

    void detach() { this.cart = null; }
}
