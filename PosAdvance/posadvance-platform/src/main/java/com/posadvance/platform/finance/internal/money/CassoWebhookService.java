package com.posadvance.platform.finance.internal.money;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.finance.api.MoneyMovementApi;
import java.math.BigDecimal;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Tiếp nhận biến động ngân hàng từ Casso và xác nhận qua CÙNG confirm service
 * với manual cashbook (DEC-11). Candidate hiện tại không chứa code Casso cũ để
 * bảo toàn (rà tĩnh toàn candidate: 0 file nhắc Casso) nên đây là adapter mới
 * theo contract đã phê duyệt; chữ ký webhook phải được xác minh ở tầng biên
 * bằng secret của provider trước khi gọi service này — không có secret hợp lệ
 * thì caller không được gọi vào đây. Không tạo thành công giả.
 */
@Service
public class CassoWebhookService {

    /** Dữ liệu giao dịch ngân hàng đã qua xác minh chữ ký ở tầng biên. */
    public record CassoTransaction(String merchantId, String providerAccountRef, String providerTransactionId,
                                   BigDecimal amount, String currency, String reference, String providerStatus) { }

    private final MoneyAccountRepository accounts;
    private final MoneyMovementConfirmService confirmService;
    private final ReconcileItemRepository reconcileItems;

    public CassoWebhookService(MoneyAccountRepository accounts, MoneyMovementConfirmService confirmService,
                               ReconcileItemRepository reconcileItems) {
        this.accounts = accounts;
        this.confirmService = confirmService;
        this.reconcileItems = reconcileItems;
    }

    @Transactional
    public MoneyMovementApi.ConfirmResult handle(CassoTransaction tx, java.util.UUID obligationId) {
        if (tx == null || tx.merchantId() == null || tx.providerAccountRef() == null
                || tx.providerTransactionId() == null || tx.providerTransactionId().isBlank()
                || tx.amount() == null || tx.amount().signum() == 0 || tx.currency() == null) {
            throw new BusinessException("CASSO_TRANSACTION_INVALID", HttpStatus.BAD_REQUEST);
        }
        MoneyAccount account = accounts
                .findByMerchantIdAndProviderAndProviderAccountRef(tx.merchantId(), "CASSO", tx.providerAccountRef())
                .orElseThrow(() -> new BusinessException("CASSO_ACCOUNT_NOT_MAPPED", HttpStatus.NOT_FOUND));
        if (!account.getCurrency().equals(tx.currency())) {
            throw new BusinessException("CASSO_CURRENCY_MISMATCH", HttpStatus.BAD_REQUEST);
        }
        // Trạng thái provider không rõ ràng: giữ reconcile, KHÔNG coi là FAILED
        // và không ghi movement cho tới khi có bằng chứng xác nhận.
        if (!"SUCCESS".equalsIgnoreCase(tx.providerStatus())
                && !"COMPLETED".equalsIgnoreCase(tx.providerStatus())) {
            ReconcileItem item = new ReconcileItem();
            item.setMerchantId(tx.merchantId());
            item.setReason("PROVIDER_STATUS_UNKNOWN");
            item.setDetail("Casso status=" + tx.providerStatus() + " tx=" + tx.providerTransactionId());
            item.setStatus("OPEN");
            item.setExcessAmount(tx.amount().abs());
            reconcileItems.save(item);
            return new MoneyMovementApi.ConfirmResult(null, "UNKNOWN", BigDecimal.ZERO, tx.amount().abs(), false);
        }
        boolean inbound = tx.amount().signum() > 0;
        return confirmService.confirm(tx.merchantId(), null, new MoneyMovementApi.ConfirmCommand(
                account.getId(),
                inbound ? MoneyMovementApi.Direction.IN : MoneyMovementApi.Direction.OUT,
                tx.amount().abs(), tx.currency(), MoneyMovementApi.SourceType.CASSO,
                tx.providerTransactionId(), tx.reference(), obligationId, "Casso bank movement"));
    }
}
