
package com.medicare.cart.application;

import com.medicare.auth.domain.Role;
import com.medicare.auth.domain.User;
import com.medicare.auth.persistence.UserRepository;
import com.medicare.cart.api.CartDtos;
import com.medicare.cart.domain.Cart;
import com.medicare.cart.persistence.CartRepository;
import com.medicare.catalog.domain.Medicine;
import com.medicare.catalog.persistence.MedicineRepository;
import com.medicare.common.error.ApiErrorCode;
import com.medicare.common.error.ApiException;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Map;

@Service
public class CartService {

    private final CartRepository carts;
    private final MedicineRepository medicines;
    private final EntityManager entityManager;
    private final UserRepository users;

    public CartService(
            CartRepository carts,
            MedicineRepository medicines,
            EntityManager entityManager,
            UserRepository users) {

        this.carts = carts;
        this.medicines = medicines;
        this.entityManager = entityManager;
        this.users = users;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public CartDtos.Quote get(User customer) {
        return quote(getOrCreate(customer));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public CartDtos.Quote put(
            User customer,
            long medicineId,
            CartDtos.ChangeItem request) {

        Cart cart = getOrCreateForUpdate(customer);

        checkVersion(cart, request.cartVersion());

        Medicine medicine = medicines.findById(medicineId)
                .orElseThrow(() ->
                        new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND));

        if (!medicine.active()) {
            throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
        }

        boolean unchanged = cart.items().stream()
                .anyMatch(item ->
                        item.medicine().id() == medicineId
                                && item.quantity() == request.quantity());

        if (!unchanged) {
            cart.addItem(medicine, request.quantity());
            incrementVersion(cart);
        }

        return quote(cart);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public CartDtos.Quote delete(
            User customer,
            long medicineId,
            long cartVersion) {

        Cart cart = getOrCreateForUpdate(customer);

        checkVersion(cart, cartVersion);

        if (cart.removeItem(medicineId)) {
            incrementVersion(cart);
        }

        return quote(cart);
    }

    private User lockCustomer(User customer) {

        User lockedCustomer = users.findByIdForUpdate(customer.id())
                .orElseThrow(() ->
                        new ApiException(ApiErrorCode.UNAUTHORIZED));

        if (!lockedCustomer.active()) {
            throw new ApiException(ApiErrorCode.UNAUTHORIZED);
        }

        if (lockedCustomer.role() != Role.CUSTOMER) {
            throw new ApiException(ApiErrorCode.FORBIDDEN);
        }

        return lockedCustomer;
    }

    private Cart getOrCreate(User customer) {

        User lockedCustomer = lockCustomer(customer);

        return carts.findByCustomerIdWithItems(lockedCustomer.id())
                .orElseGet(() ->
                        carts.saveAndFlush(new Cart(lockedCustomer)));
    }

    private Cart getOrCreateForUpdate(User customer) {

        User lockedCustomer = lockCustomer(customer);

        return carts.findByCustomerIdForUpdate(lockedCustomer.id())
                .orElseGet(() ->
                        carts.saveAndFlush(new Cart(lockedCustomer)));
    }

    private void checkVersion(Cart cart, long expected) {

        if (cart.version() != expected) {
            throw new ApiException(
                    ApiErrorCode.VERSION_CONFLICT,
                    Map.of("cartVersion",
                            "Refresh the cart and try again"));
        }
    }

    private void incrementVersion(Cart cart) {

        entityManager.lock(
                cart,
                LockModeType.OPTIMISTIC_FORCE_INCREMENT);

        entityManager.flush();
    }

    private CartDtos.Quote quote(Cart cart) {

        var lines = new ArrayList<CartDtos.Line>();
        var issues = new ArrayList<CartDtos.Issue>();

        BigDecimal total = BigDecimal.ZERO;

        boolean requiresPrescription = false;

        for (var item : cart.items()) {

            Medicine medicine = item.medicine();

            BigDecimal unit = medicine.price();

            BigDecimal subtotal = unit.multiply(
                    BigDecimal.valueOf(item.quantity()));

            boolean available =
                    medicine.active()
                            && medicine.stock() >= item.quantity();

            if (!available) {
                issues.add(new CartDtos.Issue(
                        "UNAVAILABLE", medicine.id()));
            }

            requiresPrescription |= medicine.requiresPrescription();

            total = total.add(subtotal);

            lines.add(new CartDtos.Line(
                    medicine.id(),
                    medicine.name(),
                    medicine.manufacturer(),
                    medicine.pack(),
                    item.quantity(),
                    unit.toPlainString(),
                    subtotal.toPlainString(),
                    available,
                    medicine.requiresPrescription()));
        }

        return new CartDtos.Quote(
                cart.version(),
                lines,
                total.setScale(2).toPlainString(),
                requiresPrescription,
                !lines.isEmpty() && issues.isEmpty(),
                issues);
    }
}