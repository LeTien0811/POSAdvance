package com.posadvance.platform.customer.internal;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.customer.api.CustomerApi;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** 6B-1C-BE: gan khach vao gio chi khi khach thuoc dung Chuoi. */
class CartCustomerAuthorityAdapterTest {

    @Test void acceptsOwnMerchantRejectsForeignAndMalformed() {
        var customers = mock(CustomerApi.class);
        var id = UUID.randomUUID();
        when(customers.existsForMerchant("merchant-1", id)).thenReturn(true);
        when(customers.existsForMerchant("merchant-2", id)).thenReturn(false);
        var adapter = new CartCustomerAuthorityAdapter(customers);
        assertDoesNotThrow(() -> adapter.requireCustomer("merchant-1", "store-1", id.toString()));
        var foreign = assertThrows(BusinessException.class,
                () -> adapter.requireCustomer("merchant-2", "store-1", id.toString()));
        assertEquals("CART_CUSTOMER_NOT_FOUND", foreign.getErrorCode());
        var malformed = assertThrows(BusinessException.class,
                () -> adapter.requireCustomer("merchant-1", "store-1", "khong-phai-uuid"));
        assertEquals("CART_INVALID_CUSTOMER", malformed.getErrorCode());
    }
}
