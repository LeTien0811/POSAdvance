package com.posadvance.platform.customer.internal;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.customer.api.CustomerApi;
import com.posadvance.platform.order.api.cart.CartCustomerAuthorityApi;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Module khach hang so huu xac nhan khach gan vao gio POS (6B-1C-BE):
 * khach phai thuoc dung Chuoi Kinh Doanh cua actor da xac minh.
 * Truoc goi nay chua co bean nao cai dat SPI nay nen gan khach
 * non-null se bi chan 503 CART_CUSTOMER_AUTHORITY_UNAVAILABLE.
 * Diem Kinh Doanh da duoc CartAccess kiem quyen POS_OPERATION va
 * fence truoc khi goi; khach thuoc cap Chuoi, dung chung cac Diem.
 */
@Component
@RequiredArgsConstructor
class CartCustomerAuthorityAdapter implements CartCustomerAuthorityApi {

    private final CustomerApi customers;

    @Override
    public void requireCustomer(String merchantId, String storeId, String customerId) {
        UUID id;
        try {
            id = UUID.fromString(customerId == null ? "" : customerId.trim());
        } catch (IllegalArgumentException ex) {
            throw new BusinessException("CART_INVALID_CUSTOMER", HttpStatus.BAD_REQUEST);
        }
        if (!customers.existsForMerchant(merchantId, id)) {
            throw new BusinessException("CART_CUSTOMER_NOT_FOUND", HttpStatus.NOT_FOUND);
        }
    }
}
