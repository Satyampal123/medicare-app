
package com.medicare.cart.application;

import com.medicare.auth.domain.Role;
import com.medicare.auth.domain.User;
import com.medicare.auth.persistence.UserRepository;
import com.medicare.cart.api.CartDtos;
import com.medicare.cart.domain.Cart;
import com.medicare.cart.persistence.CartRepository;
import com.medicare.catalog.domain.Medicine;
import com.medicare.catalog.persistence.MedicineRepository;
import com.medicare.common.error.ApiException;

import jakarta.persistence.EntityManager;

import java.math.BigDecimal;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CartServiceTest {

    private CartRepository carts;
    private MedicineRepository medicines;
    private EntityManager entityManager;
    private UserRepository users;

    private CartService service;
    private User customer;
    private Cart cart;
    private Medicine medicine;

    @BeforeEach
    void setUp() {

        carts = mock(CartRepository.class);
        medicines = mock(MedicineRepository.class);
        entityManager = mock(EntityManager.class);
        users = mock(UserRepository.class);

        service = new CartService(
                carts,
                medicines,
                entityManager,
                users);

        customer = mock(User.class);

        when(customer.id()).thenReturn(1L);
        when(customer.active()).thenReturn(true);
        when(customer.role()).thenReturn(Role.CUSTOMER);

        when(users.findByIdForUpdate(1L))
                .thenReturn(Optional.of(customer));

        cart = new Cart(customer);

        when(carts.findByCustomerIdWithItems(1L))
                .thenReturn(Optional.of(cart));

        when(carts.findByCustomerIdForUpdate(1L))
                .thenReturn(Optional.of(cart));

        medicine = mock(Medicine.class);

        when(medicine.id()).thenReturn(4L);
        when(medicine.name()).thenReturn("Paracetamol");
        when(medicine.manufacturer()).thenReturn("Test Pharma");
        when(medicine.pack()).thenReturn("10 tablets");
        when(medicine.price()).thenReturn(
                new BigDecimal("25.50"));
        when(medicine.active()).thenReturn(true);
        when(medicine.stock()).thenReturn(20);
        when(medicine.requiresPrescription()).thenReturn(false);

        when(medicines.findById(4L))
                .thenReturn(Optional.of(medicine));
    }

    // GET CART

    @Test
    void returnsEmptyCart() {

        CartDtos.Quote quote = service.get(customer);

        assertEquals(0L, quote.cartVersion());
        assertTrue(quote.lines().isEmpty());
        assertEquals("0.00", quote.total());
        assertFalse(quote.canCheckout());
        assertFalse(quote.requiresPrescription());
        assertTrue(quote.issues().isEmpty());
    }

    @Test
    void createsCartWhenCustomerHasNoCart() {

        when(carts.findByCustomerIdWithItems(1L))
                .thenReturn(Optional.empty());

        when(carts.saveAndFlush(any(Cart.class)))
                .thenAnswer(invocation ->
                        invocation.getArgument(0));

        CartDtos.Quote quote = service.get(customer);

        assertEquals(0L, quote.cartVersion());
        assertTrue(quote.lines().isEmpty());

        verify(carts).saveAndFlush(any(Cart.class));
    }

    @Test
    void locksCustomerBeforeLookingUpCart() {

        service.get(customer);

        InOrder order = inOrder(users, carts);

        order.verify(users).findByIdForUpdate(1L);
        order.verify(carts).findByCustomerIdWithItems(1L);
    }

    @Test
    void reusesExistingCart() {

        service.get(customer);

        verify(carts, never())
                .saveAndFlush(any(Cart.class));
    }

    // ADD AND UPDATE ITEMS

    @Test
    void addsMedicineToCart() {

        CartDtos.Quote quote = service.put(
                customer,
                4L,
                new CartDtos.ChangeItem(2, 0L));

        assertEquals(1, quote.lines().size());
        assertEquals(2, quote.lines().get(0).quantity());
        assertEquals("51.00", quote.total());
        assertTrue(quote.canCheckout());

        verify(entityManager).flush();
    }

    @Test
    void replacesExistingQuantity() {

        cart.addItem(medicine, 2);

        CartDtos.Quote quote = service.put(
                customer,
                4L,
                new CartDtos.ChangeItem(5, 0L));

        assertEquals(1, quote.lines().size());
        assertEquals(5, quote.lines().get(0).quantity());
        assertEquals("127.50", quote.total());

        verify(entityManager).flush();
    }

    @Test
    void identicalQuantityDoesNotTriggerFlush() {

        cart.addItem(medicine, 2);

        CartDtos.Quote quote = service.put(
                customer,
                4L,
                new CartDtos.ChangeItem(2, 0L));

        assertEquals(1, quote.lines().size());
        assertEquals(2, quote.lines().get(0).quantity());

        verify(entityManager, never()).flush();
    }

    // DELETE ITEMS

    @Test
    void removesExistingMedicine() {

        cart.addItem(medicine, 2);

        CartDtos.Quote quote = service.delete(
                customer, 4L, 0L);

        assertTrue(quote.lines().isEmpty());
        assertEquals("0.00", quote.total());
        assertFalse(quote.canCheckout());

        verify(entityManager).flush();
    }

    @Test
    void removingNonexistentMedicineIsNoOp() {

        CartDtos.Quote quote = service.delete(
                customer, 999L, 0L);

        assertTrue(quote.lines().isEmpty());
        assertEquals(0L, quote.cartVersion());

        verify(entityManager, never()).flush();
    }

    // MEDICINE VALIDATION

    @Test
    void rejectsNonexistentMedicine() {

        when(medicines.findById(999L))
                .thenReturn(Optional.empty());

        assertThrows(ApiException.class, () ->
                service.put(
                        customer,
                        999L,
                        new CartDtos.ChangeItem(1, 0L)));

        assertTrue(cart.items().isEmpty());

        verify(entityManager, never()).flush();
    }

    @Test
    void rejectsInactiveMedicine() {

        when(medicine.active()).thenReturn(false);

        assertThrows(ApiException.class, () ->
                service.put(
                        customer,
                        4L,
                        new CartDtos.ChangeItem(1, 0L)));

        assertTrue(cart.items().isEmpty());

        verify(entityManager, never()).flush();
    }

    // AVAILABILITY

    @Test
    void insufficientStockPreventsCheckout() {

        cart.addItem(medicine, 5);

        when(medicine.stock()).thenReturn(2);

        CartDtos.Quote quote = service.get(customer);

        assertFalse(quote.canCheckout());
        assertFalse(quote.lines().get(0).available());
        assertEquals(1, quote.issues().size());
        assertEquals("UNAVAILABLE",
                quote.issues().get(0).code());
    }

    @Test
    void sufficientStockAllowsCheckout() {

        cart.addItem(medicine, 5);

        when(medicine.stock()).thenReturn(5);

        CartDtos.Quote quote = service.get(customer);

        assertTrue(quote.canCheckout());
        assertTrue(quote.lines().get(0).available());
        assertTrue(quote.issues().isEmpty());
    }

    @Test
    void existingInactiveMedicinePreventsCheckout() {

        cart.addItem(medicine, 2);

        when(medicine.active()).thenReturn(false);

        CartDtos.Quote quote = service.get(customer);

        assertFalse(quote.canCheckout());
        assertFalse(quote.lines().get(0).available());
        assertEquals(1, quote.issues().size());
    }

    // PRICE CALCULATION

    @Test
    void usesCurrentMedicinePrice() {

        cart.addItem(medicine, 2);

        when(medicine.price()).thenReturn(
                new BigDecimal("30.00"));

        CartDtos.Quote quote = service.get(customer);

        assertEquals("30.00",
                quote.lines().get(0).unitPrice());

        assertEquals("60.00",
                quote.lines().get(0).subtotal());

        assertEquals("60.00", quote.total());
    }

    @Test
    void calculatesSubtotalCorrectly() {

        cart.addItem(medicine, 3);

        CartDtos.Quote quote = service.get(customer);

        assertEquals("76.50",
                quote.lines().get(0).subtotal());

        assertEquals("76.50", quote.total());
    }

    // PRESCRIPTION REQUIREMENT

    @Test
    void identifiesPrescriptionMedicine() {

        cart.addItem(medicine, 1);

        when(medicine.requiresPrescription())
                .thenReturn(true);

        CartDtos.Quote quote = service.get(customer);

        assertTrue(quote.requiresPrescription());
        assertTrue(
                quote.lines().get(0).requiresPrescription());
    }

    // VERSION CONFLICTS

    @Test
    void rejectsStalePutVersion() {

        assertThrows(ApiException.class, () ->
                service.put(
                        customer,
                        4L,
                        new CartDtos.ChangeItem(2, 1L)));

        assertTrue(cart.items().isEmpty());

        verifyNoInteractions(medicines);
        verify(entityManager, never()).flush();
    }

    @Test
    void rejectsStaleDeleteVersion() {

        cart.addItem(medicine, 2);

        assertThrows(ApiException.class, () ->
                service.delete(customer, 4L, 1L));

        assertEquals(1, cart.items().size());
        assertEquals(2, cart.items().get(0).quantity());

        verify(entityManager, never()).flush();
    }

    // CUSTOMER VALIDATION

    @Test
    void rejectsInactiveCustomer() {

        when(customer.active()).thenReturn(false);

        assertThrows(ApiException.class, () ->
                service.get(customer));

        verifyNoInteractions(carts, medicines);
    }

    @Test
    void rejectsAdminUser() {

        when(customer.role()).thenReturn(Role.ADMIN);

        assertThrows(ApiException.class, () ->
                service.get(customer));

        verifyNoInteractions(carts, medicines);
    }

    @Test
    void rejectsMissingCustomer() {

        when(users.findByIdForUpdate(1L))
                .thenReturn(Optional.empty());

        assertThrows(ApiException.class, () ->
                service.get(customer));

        verifyNoInteractions(carts, medicines);
    }
}
