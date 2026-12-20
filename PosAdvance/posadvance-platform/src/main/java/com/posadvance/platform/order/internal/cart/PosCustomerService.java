package com.posadvance.platform.order.internal.cart;

import com.posadvance.platform.customer.api.CustomerApi;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Khach ghi no tai quay POS (6B-1-BE tim chi doc; 6B-1C-BE tra cuu
 * ten + SDT va tao/gan khach khi bam Tao & gan khach de ghi no):
 * quyen POS_OPERATION tai dung Diem Kinh Doanh qua {@link CartAccess}
 * (WorkingContext + fence + ca lam viec nhu catalog/gio), Chuoi Kinh
 * Doanh lay tu actor da xac minh, giao dien khong gui ma Chuoi.
 * Tra cuu tuyet doi khong tao khach; chi resolve-for-debt moi tao,
 * theo dung contract POS rieng, khong dung resolveOrCreate quan tri.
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

    /** Tra cứu tên + SĐT chỉ đọc; NOT_FOUND là trạng thái bình thường. */
    public CustomerApi.PosLookupResult lookup(String storeId, String name, String phone) {
        return access.store(storeId, (actor, store) ->
                customers.lookupForPosDebt(actor.merchantId(), name, phone));
    }

    /**
     * Tạo/lấy khách khi thu ngân bấm Tạo & gắn khách để ghi nợ, lúc giỏ
     * chưa chốt. Sau đó giao diện gắn khách vào giỏ bằng lệnh giỏ hiện
     * hữu kèm expectedVersion; nợ chỉ phát sinh khi checkout thành công.
     */
    public CustomerApi.PosResolveResult resolveForDebt(String storeId, String name, String phone) {
        return access.store(storeId, (actor, store) ->
                customers.resolveForPosDebt(actor.merchantId(), name, phone));
    }
}
