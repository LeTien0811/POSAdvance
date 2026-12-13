package com.posadvance.platform.order.internal.credit;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.finance.api.MoneyMovementApi;
import com.posadvance.platform.finance.api.ObligationApi;
import java.math.BigDecimal; import java.util.Objects; import java.util.UUID;
import org.springframework.http.HttpStatus; import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
/** Cọc/trả một phần/công nợ (DEC-10/11): nghĩa vụ Finance được tạo idempotent
 *  theo nguồn (ORDER_CREDIT, sourceKey) ngay khi mở credit và link vào bản ghi
 *  Order, để collect phân bổ allocation thật thay vì obligationId null. Tiền
 *  thật đi qua MoneyMovementApi.confirm (cùng confirm service manual/Casso),
 *  allocation bị chặn bởi nghĩa vụ còn lại ở cả hai phía. */
@Service
public class OrderCreditService {
    /** Loại nguồn nghĩa vụ Finance cho công nợ/cọc gắn đơn. */
    static final String FINANCE_SOURCE_TYPE = "ORDER_CREDIT";
    private final OrderCreditObligationRepository repo; private final MoneyMovementApi money;
    private final ObligationApi obligations;
    public OrderCreditService(OrderCreditObligationRepository repo, MoneyMovementApi money,
                              ObligationApi obligations){
        this.repo=repo;this.money=money;this.obligations=obligations;
    }

    // --- Helper đặt trên luồng chính theo Coding Standards ---

    /** Tạo (hoặc đọc lại khi retry) nghĩa vụ Finance và link nếu chưa link. */
    private UUID ensureFinanceObligation(String merchantId, String storeId, String currency,
                                         OrderCreditObligation obligation){
        var view = obligations.create(merchantId, new ObligationApi.CreateCommand(
            storeId, FINANCE_SOURCE_TYPE, obligation.getSourceKey(), currency,
            obligation.getTotalAmount()));
        if (obligation.getFinanceObligationId() == null) {
            obligation.linkFinanceObligation(view.obligationId());
            repo.save(obligation);
        } else if (!obligation.getFinanceObligationId().equals(view.obligationId())) {
            // Link cũ trỏ nghĩa vụ khác nguồn: không tự sửa âm thầm.
            throw new BusinessException("ORDER_CREDIT_FINANCE_LINK_CONFLICT", HttpStatus.CONFLICT);
        }
        return view.obligationId();
    }

    // --- Luồng nghiệp vụ chính ---

    @Transactional
    public OrderCreditObligation openCredit(String merchantId, String storeId, UUID orderId,
                                            UUID customerId, String sourceKey, String currency,
                                            BigDecimal creditAmount){
        if(creditAmount==null||creditAmount.signum()<=0)
            throw new BusinessException("CREDIT_AMOUNT_MUST_BE_POSITIVE",HttpStatus.BAD_REQUEST);
        if(sourceKey==null||sourceKey.isBlank()||orderId==null)
            throw new BusinessException("CREDIT_SOURCE_REQUIRED",HttpStatus.BAD_REQUEST);
        var existing = repo.findByMerchantIdAndSourceKey(merchantId,sourceKey);
        OrderCreditObligation obligation;
        if (existing.isPresent()) {
            obligation = existing.get();
            // Retry cùng khóa nhưng khác đơn/khách/số tiền là xung đột dữ kiện.
            if (!obligation.getOrderId().equals(orderId)
                    || !Objects.equals(obligation.getCustomerId(), customerId)
                    || obligation.getTotalAmount().compareTo(creditAmount) != 0)
                throw new BusinessException("ORDER_CREDIT_SOURCE_CONFLICT",HttpStatus.CONFLICT);
        } else {
            obligation = repo.save(new OrderCreditObligation(merchantId,orderId,customerId,
                sourceKey,"CREDIT",creditAmount));
        }
        // Cùng transaction: mở credit không thành công nếu nghĩa vụ Finance
        // không tạo được; retry tự chữa link cho bản ghi tạo trước contract này.
        ensureFinanceObligation(merchantId, storeId, currency, obligation);
        return obligation;
    }
    /** Thu tiền thật (cọc/trả một phần/trả nợ): confirm movement trước, rồi mới cộng settled. */
    @Transactional
    public MoneyMovementApi.ConfirmResult collect(String merchantId,String actorMembershipId,
            String obligationSourceKey,UUID accountId,BigDecimal amount,String currency,
            MoneyMovementApi.SourceType sourceType,String receiptSourceKey){
        var obligation=repo.findByMerchantIdAndSourceKey(merchantId,obligationSourceKey)
            .orElseThrow(()->new BusinessException("ORDER_OBLIGATION_NOT_FOUND",HttpStatus.NOT_FOUND));
        BigDecimal remaining=obligation.getTotalAmount().subtract(obligation.getSettledAmount());
        if(amount==null||amount.signum()<=0)
            throw new BusinessException("COLLECTION_AMOUNT_MUST_BE_POSITIVE",HttpStatus.BAD_REQUEST);
        if(amount.compareTo(remaining)>0)
            throw new BusinessException("COLLECTION_EXCEEDS_OBLIGATION_REMAINING",HttpStatus.CONFLICT);
        // Bản ghi cũ chưa link: tạo/link nghĩa vụ Finance trước khi thu để
        // allocation không bị bỏ qua (store không lưu ở Order credit nên null;
        // ObligationApi chỉ xung đột store khi cả hai phía đều có giá trị).
        UUID financeObligationId = ensureFinanceObligation(merchantId, null, currency, obligation);
        var result=money.confirm(merchantId,actorMembershipId,new MoneyMovementApi.ConfirmCommand(
            accountId,MoneyMovementApi.Direction.IN,amount,currency,sourceType,receiptSourceKey,
            obligationSourceKey,financeObligationId,"Order credit/deposit collection"));
        if (!result.duplicate() && "CONFIRMED".equals(result.status())) {
            obligation.applySettlement(amount);
            repo.save(obligation);
        }
        return result;
    }
}
