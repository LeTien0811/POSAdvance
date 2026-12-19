package com.posadvance.platform.price.internal.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.price.internal.entity.PricingChangeAudit;
import com.posadvance.platform.price.internal.repository.PricingChangeAuditRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Ghi pricing_change_audit cùng transaction với thay đổi giá (Đợt 4
 * Commit 1 nối các đường ghi hiện hữu; Commit 2b nối nốt EARLY_STOP/
 * expectedVersion theo API WorkingContext mới).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PricingAuditWriter {

    /** Múi giờ dữ liệu lịch giá cũ/hiện hữu (quyết định Owner Đợt 4). */
    public static final ZoneId PRICING_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private final PricingChangeAuditRepository auditRepository;

    public void record(String merchantId, String storeId, String productId, String unitCode,
                       String priceTier, String action, String actorMembershipId,
                       BigDecimal oldPrice, BigDecimal newPrice, String currencyCode,
                       LocalDateTime startsAt, LocalDateTime endsAt, String reason) {
        record(merchantId, storeId, productId, unitCode, priceTier, action,
                actorMembershipId, oldPrice, newPrice, currencyCode,
                startsAt, endsAt, reason, null, null, null);
    }

    /** Ghi audit đầy đủ actor/context/reason/correlation (Commit 2b). */
    public void record(String merchantId, String storeId, String productId, String unitCode,
                       String priceTier, String action, String actorMembershipId,
                       BigDecimal oldPrice, BigDecimal newPrice, String currencyCode,
                       LocalDateTime startsAt, LocalDateTime endsAt, String reason,
                       String contextType, String contextId, String correlationId) {
        if (reason != null && reason.length() > 500) {
            throw new BusinessException("Lý do tối đa 500 ký tự.",
                    HttpStatus.BAD_REQUEST, "PRICING_REASON_INVALID");
        }
        if (unitCode == null || unitCode.isBlank()) {
            // Dòng legacy chưa ánh xạ đơn vị (dirty-data gate V5_145):
            // không bịa unit_code cho audit, ghi log để Owner đối soát.
            log.warn("Pricing audit skipped, unit_code unresolved: merchant={} product={} tier={} action={}",
                    merchantId, productId, priceTier, action);
            return;
        }
        auditRepository.save(PricingChangeAudit.builder()
                .auditId(UUID.randomUUID().toString())
                .merchantId(merchantId)
                .storeId(storeId)
                .productId(productId)
                .unitCode(unitCode)
                .priceTier(priceTier)
                .action(action)
                .actorMembershipId(actorMembershipId)
                .oldPrice(oldPrice)
                .newPrice(newPrice)
                .currencyCode(currencyCode != null ? currencyCode : "VND")
                .startsAt(toOffset(startsAt))
                .endsAt(toOffset(endsAt))
                .reason(reason)
                .contextType(contextType)
                .contextId(contextId)
                .correlationId(correlationId != null && !correlationId.isBlank()
                        ? correlationId : UUID.randomUUID().toString())
                .build());
    }

    /** Ghi audit với mốc Instant canonical (Đợt 4 Commit 2a). */
    public void record(String merchantId, String storeId, String productId, String unitCode,
                       String priceTier, String action, String actorMembershipId,
                       BigDecimal oldPrice, BigDecimal newPrice, String currencyCode,
                       Instant startsAt, Instant endsAt, String reason) {
        record(merchantId, storeId, productId, unitCode, priceTier, action,
                actorMembershipId, oldPrice, newPrice, currencyCode,
                startsAt == null ? null : LocalDateTime.ofInstant(startsAt, PRICING_ZONE),
                endsAt == null ? null : LocalDateTime.ofInstant(endsAt, PRICING_ZONE),
                reason);
    }

    public void record(String merchantId, String storeId, String productId, String unitCode,
                       String priceTier, String action, String actorMembershipId,
                       BigDecimal oldPrice, BigDecimal newPrice, String currencyCode,
                       Instant startsAt, Instant endsAt, String reason,
                       String contextType, String contextId, String correlationId) {
        record(merchantId, storeId, productId, unitCode, priceTier, action,
                actorMembershipId, oldPrice, newPrice, currencyCode,
                startsAt == null ? null : LocalDateTime.ofInstant(startsAt, PRICING_ZONE),
                endsAt == null ? null : LocalDateTime.ofInstant(endsAt, PRICING_ZONE),
                reason, contextType, contextId, correlationId);
    }

    /** LocalDateTime lịch giá là giờ Asia/Ho_Chi_Minh, không phải UTC. */
    public static OffsetDateTime toOffset(LocalDateTime value) {
        return value == null ? null : value.atZone(PRICING_ZONE).toOffsetDateTime();
    }
}
