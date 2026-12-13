package com.posadvance.platform.finance.api;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

/**
 * Contract công khai tạo nghĩa vụ tài chính (phải thu/trả) có nguồn chứng minh.
 *
 * <p>Idempotent theo (merchantId, sourceType, sourceId) — trùng với unique
 * constraint {@code uq_obligation_source}: retry cùng nguồn và cùng dữ kiện
 * (store, currency, totalAmount) trả nghĩa vụ cũ với {@code duplicate=true},
 * không tạo nghĩa vụ thứ hai. Cùng nguồn nhưng dữ kiện khác bị từ chối 409
 * {@code OBLIGATION_SOURCE_CONFLICT} vì tổng nghĩa vụ là bất biến sau khi ghi;
 * muốn sửa phải qua nghiệp vụ điều chỉnh riêng, không ghi đè âm thầm.</p>
 *
 * <p>Mọi truy vấn đều kèm merchantId (tenant isolation): nghĩa vụ của Merchant
 * khác bị che như không tồn tại. Caller chịu trách nhiệm authorization và
 * chứng minh nguồn (vd đơn đã chốt + điều khoản tín dụng) trước khi gọi;
 * Finance chỉ sở hữu nghĩa vụ, movement và allocation.</p>
 */
public interface ObligationApi {

    /** Lệnh tạo nghĩa vụ từ một nguồn nghiệp vụ đã được chứng minh. */
    record CreateCommand(String storeId, String sourceType, String sourceId,
                         String currency, BigDecimal totalAmount) { }

    /** Ảnh chụp nghĩa vụ; remainingAmount = totalAmount - settledAmount. */
    record ObligationView(UUID obligationId, String merchantId, String storeId,
                          String sourceType, String sourceId, String currency,
                          BigDecimal totalAmount, BigDecimal settledAmount,
                          BigDecimal remainingAmount, String status, boolean duplicate) { }

    /**
     * Tạo nghĩa vụ OPEN trong transaction của caller, hoặc trả nghĩa vụ cũ khi
     * retry cùng nguồn/dữ kiện. totalAmount phải &gt; 0, tối đa 2 chữ số thập
     * phân (khớp numeric(19,2)); currency bắt buộc.
     */
    ObligationView create(String merchantId, CreateCommand command);

    /** Đọc nghĩa vụ theo nguồn trong scope Merchant; rỗng nếu không có/khác tenant. */
    Optional<ObligationView> findBySource(String merchantId, String sourceType, String sourceId);

    /** Đọc nghĩa vụ theo id trong scope Merchant; rỗng nếu không có/khác tenant. */
    Optional<ObligationView> findById(String merchantId, UUID obligationId);
}
