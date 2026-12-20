package com.posadvance.platform.order.internal.cart;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.order.api.cart.CartContracts.Payment;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** 6A-4b: kiem tra thanh toan ket hop toi da 2 phuong thuc. */
class CartCheckout6A4bTest {

    @Test
    void combinedCashAndDebtSumsToTotal() {
        var payments = CartService.validatePayments(List.of(
                new Payment("cash", new BigDecimal("60000"), null),
                new Payment("DEBT", new BigDecimal("40000"), null)),
                new BigDecimal("100000"), "customer-1");
        assertEquals(2, payments.size());
        assertEquals("CASH", payments.get(0).method());
        assertEquals(new BigDecimal("60000.00"), payments.get(0).amount());
    }

    @Test
    void debtWithoutCustomerBlocked() {
        var ex = assertThrows(BusinessException.class, () -> CartService.validatePayments(
                List.of(new Payment("DEBT", new BigDecimal("100000"), null)),
                new BigDecimal("100000"), null));
        assertEquals("CART_DEBT_CUSTOMER_REQUIRED", ex.getErrorCode());
    }

    @Test
    void moreThanTwoMethodsBlocked() {
        var ex = assertThrows(BusinessException.class, () -> CartService.validatePayments(List.of(
                new Payment("CASH", new BigDecimal("1"), null),
                new Payment("MANUAL_TRANSFER", new BigDecimal("1"), null),
                new Payment("DEBT", new BigDecimal("1"), null)),
                new BigDecimal("3"), "customer-1"));
        assertEquals("CART_PAYMENT_COUNT_INVALID", ex.getErrorCode());
    }

    @Test
    void duplicateMethodAndTotalMismatchBlocked() {
        assertEquals("CART_PAYMENT_METHOD_INVALID",
                assertThrows(BusinessException.class, () -> CartService.validatePayments(List.of(
                        new Payment("CASH", new BigDecimal("50"), null),
                        new Payment("CASH", new BigDecimal("50"), null)),
                        new BigDecimal("100"), null)).getErrorCode());
        assertEquals("CART_PAYMENT_TOTAL_MISMATCH",
                assertThrows(BusinessException.class, () -> CartService.validatePayments(
                        List.of(new Payment("CASH", new BigDecimal("99"), null)),
                        new BigDecimal("100"), null)).getErrorCode());
    }

    @Test
    void zeroTotalAllowsNoPaymentButRejectsPayment() {
        assertTrue(CartService.validatePayments(List.of(), BigDecimal.ZERO, null).isEmpty());
        assertEquals("CART_PAYMENT_TOTAL_MISMATCH",
                assertThrows(BusinessException.class, () -> CartService.validatePayments(
                        List.of(new Payment("CASH", new BigDecimal("1"), null)),
                        BigDecimal.ZERO, null)).getErrorCode());
    }

    @Test
    void unsupportedMethodBlocked() {
        assertEquals("CART_PAYMENT_METHOD_INVALID",
                assertThrows(BusinessException.class, () -> CartService.validatePayments(
                        List.of(new Payment("CARD", new BigDecimal("100"), null)),
                        new BigDecimal("100"), null)).getErrorCode());
    }
}
