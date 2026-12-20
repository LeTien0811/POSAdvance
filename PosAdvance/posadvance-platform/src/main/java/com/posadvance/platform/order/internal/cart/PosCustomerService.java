package com.posadvance.platform.order.internal.cart;

import com.posadvance.platform.customer.api.CustomerApi;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Tim khach hien huu cho POS ban no (6B-1-BE): chi doc, quyen
 * POS_OPERATION tai dung Diem Kinh Doanh qua {@link CartAccess}
 * (WorkingContext + fence + ca lam viec nhu catalog/gio), Chuoi
 * Kinh Doanh lay tu actor da xac minh. Khong tao nhanh khach tai
 * quay o Dot 6B theo Owner decision: endpoint nay khong goi
 * resolveOrCreate duoi bat ky hinh thuc nao.
 */
@Service
@RequiredArgsConstructor
@Transactional(rollbackFor = Exception.class)
public class PosCustomerService {

    private final CartAccess access;
    private final CustomerApi customers;

    public CustomerApi.SearchPage search(String storeId, String keyword,
            int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw CartAccess.error("POS_CUSTOMER_INVALID_PAGE", HttpStatus.BAD_REQUEST);
        }
        return access.store(storeId, (actor, store) ->
                customers.searchExisting(actor.merchantId(), keyword, page, size));
    }
}
