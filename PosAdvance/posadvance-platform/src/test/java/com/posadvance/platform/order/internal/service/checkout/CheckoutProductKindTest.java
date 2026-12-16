package com.posadvance.platform.order.internal.service.checkout;

import com.posadvance.platform.common.exception.BusinessException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CheckoutProductKindTest {
    @Test
    void refusesUnclassifiedProductEvidence() {
        for (String kind : new String[] {null, "", "OTHER"}) {
            var error = assertThrows(BusinessException.class,
                    () -> OrderCheckoutTransactionService.requireProductKind(kind));
            assertEquals(HttpStatus.CONFLICT, error.getStatus());
            assertEquals("PRODUCT_KIND_REQUIRED", error.getMessage());
        }
    }

    @Test
    void acceptsBothClassifiedKinds() {
        assertEquals("GOODS", OrderCheckoutTransactionService.requireProductKind("GOODS"));
        assertEquals("SERVICE", OrderCheckoutTransactionService.requireProductKind("SERVICE"));
    }
}
