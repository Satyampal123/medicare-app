
package com.medicare.cart.domain;

import com.medicare.auth.domain.User;
import com.medicare.catalog.domain.Medicine;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CartTest {

    private User customer;
    private Medicine medicine;
    private Cart cart;

    @BeforeEach
    void setUp() {

        customer = mock(User.class);
        medicine = mock(Medicine.class);

        when(customer.id()).thenReturn(1L);
        when(medicine.id()).thenReturn(4L);

        cart = new Cart(customer);
    }

    // CART CREATION

    @Test
    void createsEmptyCart() {

        assertTrue(cart.items().isEmpty());
        assertEquals(0L, cart.version());
        assertSame(customer, cart.customer());
    }

    // ADD MEDICINE

    @Test
    void addsNewMedicine() {

        CartItem item = cart.addItem(medicine, 2);

        assertEquals(1, cart.items().size());
        assertEquals(2, item.quantity());
        assertSame(medicine, item.medicine());
    }

    @Test
    void updatesExistingMedicineQuantity() {

        cart.addItem(medicine, 2);
        cart.addItem(medicine, 5);

        assertEquals(1, cart.items().size());
        assertEquals(5, cart.items().get(0).quantity());
    }

    @Test
    void identicalQuantityKeepsExistingItem() {

        CartItem first = cart.addItem(medicine, 3);
        CartItem second = cart.addItem(medicine, 3);

        assertSame(first, second);
        assertEquals(1, cart.items().size());
        assertEquals(3, second.quantity());
    }

    @Test
    void addsDifferentMedicines() {

        Medicine secondMedicine = mock(Medicine.class);

        when(secondMedicine.id()).thenReturn(5L);

        cart.addItem(medicine, 2);
        cart.addItem(secondMedicine, 3);

        assertEquals(2, cart.items().size());
        assertEquals(2, cart.findItem(4L).quantity());
        assertEquals(3, cart.findItem(5L).quantity());
    }

    // FIND MEDICINE

    @Test
    void findsExistingMedicine() {

        CartItem item = cart.addItem(medicine, 2);

        assertSame(item, cart.findItem(4L));
    }

    @Test
    void returnsNullForMissingMedicine() {

        assertNull(cart.findItem(999L));
    }

    // REMOVE MEDICINE

    @Test
    void removesExistingMedicine() {

        cart.addItem(medicine, 2);

        assertTrue(cart.removeItem(4L));
        assertTrue(cart.items().isEmpty());
        assertNull(cart.findItem(4L));
    }

    @Test
    void removingMissingMedicineReturnsFalse() {

        cart.addItem(medicine, 2);

        assertFalse(cart.removeItem(999L));
        assertEquals(1, cart.items().size());
    }

    @Test
    void removingSameMedicineTwiceIsNoOp() {

        cart.addItem(medicine, 2);

        assertTrue(cart.removeItem(4L));
        assertFalse(cart.removeItem(4L));
    }

    // QUANTITY VALIDATION

    @ParameterizedTest
    @ValueSource(ints = {-1, 0, 100, 101})
    void rejectsInvalidNewQuantity(int quantity) {

        assertThrows(IllegalArgumentException.class,
                () -> cart.addItem(medicine, quantity));

        assertTrue(cart.items().isEmpty());
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 99})
    void acceptsValidQuantityBoundaries(int quantity) {

        CartItem item = cart.addItem(medicine, quantity);

        assertEquals(quantity, item.quantity());
        assertEquals(1, cart.items().size());
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 0, 100})
    void rejectsInvalidQuantityUpdate(int quantity) {

        cart.addItem(medicine, 5);

        assertThrows(IllegalArgumentException.class,
                () -> cart.addItem(medicine, quantity));

        assertEquals(5, cart.findItem(4L).quantity());
    }

    // COLLECTION PROTECTION

    @Test
    void preventsExternalCollectionModification() {

        cart.addItem(medicine, 2);

        assertThrows(
                UnsupportedOperationException.class,
                () -> cart.items().clear());

        assertEquals(1, cart.items().size());
    }

    @Test
    void returnedCollectionIsASnapshot() {

        cart.addItem(medicine, 2);

        var snapshot = cart.items();

        cart.removeItem(4L);

        assertEquals(1, snapshot.size());
        assertTrue(cart.items().isEmpty());
    }
}
