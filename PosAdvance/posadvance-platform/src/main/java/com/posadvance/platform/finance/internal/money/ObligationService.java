package com.posadvance.platform.finance.internal.money;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.finance.api.ObligationApi;
import java.math.BigDecimal;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Tạo nghĩa vụ tài chính idempotent theo nguồn (REMAINING_CONTRACTS mục 2).
 *
 * <p>Unique bền vững (merchant_id, source_type, source_id) là hàng rào cuối:
 * hai transaction đua nhau tạo cùng nguồn thì một bên nhận constraint
 * violation và rollback; retry sau đó đọc được nghĩa vụ đã ghi với
 * duplicate=true. Cùng mẫu với PromotionClaim/MoneyMovement hiện hữu.</p>
 */
@Service
public class ObligationService implements ObligationApi {

    private final ObligationRepository obligations;

    public ObligationService(ObligationRepository obligations) {
        this.obligations = obligations;
    }

    // --- Helper đặt trên luồng chính theo Coding Standards ---

    private static BusinessException bad(String code) {
        return new BusinessException(code, HttpStatus.BAD_REQUEST);
    }

    private static void validate(String merchantId, CreateCommand cmd) {
        if (merchantId == null || merchantId.isBlank() || cmd == null
                || cmd.sourceType() == null || cmd.sourceType().isBlank() || cmd.sourceType().length() > 64
                || cmd.sourceId() == null || cmd.sourceId().isBlank() || cmd.sourceId().length() > 255
                || cmd.currency() == null || cmd.currency().isBlank() || cmd.currency().length() > 8) {
            throw bad("OBLIGATION_COMMAND_INVALID");
        }
        if (cmd.totalAmount() == null || cmd.totalAmount().signum() <= 0) {
            throw bad("OBLIGATION_AMOUNT_MUST_BE_POSITIVE");
        }
        BigDecimal amount = cmd.totalAmount().stripTrailingZeros();
        if (amount.scale() > 2 || amount.precision() - amount.scale() > 17) {
            throw bad("OBLIGATION_AMOUNT_OUT_OF_RANGE");
        }
    }

    private static ObligationView view(Obligation o, boolean duplicate) {
        return new ObligationView(o.getId(), o.getMerchantId(), o.getStoreId(),
                o.getSourceType(), o.getSourceId(), o.getCurrency(), o.getTotalAmount(),
                o.getSettledAmount(), o.getTotalAmount().subtract(o.getSettledAmount()),
                o.getStatus(), duplicate);
    }

    /** Cùng nguồn nhưng khác dữ kiện là xung đột, không phải retry. */
    private static void requireSameFacts(Obligation existing, CreateCommand cmd) {
        boolean storeConflict = existing.getStoreId() != null && cmd.storeId() != null
                && !existing.getStoreId().equals(cmd.storeId());
        if (storeConflict || !existing.getCurrency().equals(cmd.currency())
                || existing.getTotalAmount().compareTo(cmd.totalAmount()) != 0) {
            throw new BusinessException("OBLIGATION_SOURCE_CONFLICT", HttpStatus.CONFLICT);
        }
    }

    // --- Luồng nghiệp vụ chính ---

    @Override
    @Transactional
    public ObligationView create(String merchantId, CreateCommand cmd) {
        validate(merchantId, cmd);
        var existing = obligations.findByMerchantIdAndSourceTypeAndSourceId(
                merchantId, cmd.sourceType(), cmd.sourceId());
        if (existing.isPresent()) {
            requireSameFacts(existing.get(), cmd);
            return view(existing.get(), true);
        }
        Obligation obligation = new Obligation();
        obligation.setMerchantId(merchantId);
        obligation.setStoreId(cmd.storeId());
        obligation.setSourceType(cmd.sourceType());
        obligation.setSourceId(cmd.sourceId());
        obligation.setCurrency(cmd.currency());
        obligation.setTotalAmount(cmd.totalAmount());
        obligation.setSettledAmount(BigDecimal.ZERO);
        obligation.setStatus("OPEN");
        // Flush ngay để constraint violation (đua tạo cùng nguồn) nổ trong
        // transaction này thay vì lúc commit của caller.
        return view(obligations.saveAndFlush(obligation), false);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<ObligationView> findBySource(String merchantId, String sourceType, String sourceId) {
        if (merchantId == null || merchantId.isBlank() || sourceType == null || sourceId == null) {
            return Optional.empty();
        }
        return obligations.findByMerchantIdAndSourceTypeAndSourceId(merchantId, sourceType, sourceId)
                .map(o -> view(o, false));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<ObligationView> findById(String merchantId, UUID obligationId) {
        if (merchantId == null || merchantId.isBlank() || obligationId == null) {
            return Optional.empty();
        }
        return obligations.findById(obligationId)
                .filter(o -> Objects.equals(merchantId, o.getMerchantId()))
                .map(o -> view(o, false));
    }
}
