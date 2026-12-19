package com.posadvance.platform.price.internal.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import jakarta.validation.Validation;
import jakarta.validation.Validator;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.price.api.dto.management.BulkPriceAdjustmentRequest;
import com.posadvance.platform.price.api.dto.request.MerchantBasePriceRequest;
import com.posadvance.platform.price.api.dto.request.PromotionActionRequest;
import com.posadvance.platform.price.api.dto.request.PromotionRequest;
import com.posadvance.platform.price.api.dto.request.ScheduledPricingRequest;
import com.posadvance.platform.price.api.dto.request.StoreBasePriceRequest;
import com.posadvance.platform.price.internal.enums.PriceChangeType;
import com.posadvance.platform.price.internal.enums.PriceScope;
import com.posadvance.platform.price.internal.repository.PricingChangeAuditRepository;
import com.posadvance.platform.price.internal.repository.ProductPriceHistoryRepository;
import com.posadvance.platform.price.internal.repository.PromotionChangeAuditRepository;

/** C2 mục 2: reason không được vượt cột audit/history rồi mới lỗi DB. */
class AuditReasonValidationTest {

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    @Test
    void pricingRequestReasonsAreLimitedTo255() {
        String tooLong = "x".repeat(256);

        MerchantBasePriceRequest merchant = new MerchantBasePriceRequest();
        merchant.setBaseSalePrice(BigDecimal.ONE);
        merchant.setReason(tooLong);
        StoreBasePriceRequest store = new StoreBasePriceRequest();
        store.setStoreId("store-1");
        store.setBaseSalePrice(BigDecimal.ONE);
        store.setReason(tooLong);
        ScheduledPricingRequest scheduled = new ScheduledPricingRequest();
        scheduled.setStartsAt(LocalDateTime.now());
        scheduled.setEndsAt(LocalDateTime.now().plusDays(1));
        scheduled.setReason(tooLong);
        BulkPriceAdjustmentRequest bulk = new BulkPriceAdjustmentRequest(
                null, null, null, null, null, null, tooLong, null);

        assertThat(validator.validate(merchant)).anyMatch(v -> "reason".equals(v.getPropertyPath().toString()));
        assertThat(validator.validate(store)).anyMatch(v -> "reason".equals(v.getPropertyPath().toString()));
        assertThat(validator.validate(scheduled)).anyMatch(v -> "reason".equals(v.getPropertyPath().toString()));
        assertThat(validator.validate(bulk)).anyMatch(v -> "reason".equals(v.getPropertyPath().toString()));
    }

    @Test
    void promotionRequestReasonsAreLimitedTo500() {
        String tooLong = "x".repeat(501);
        PromotionRequest request = new PromotionRequest();
        request.setReason(tooLong);
        PromotionActionRequest action = new PromotionActionRequest();
        action.setReason(tooLong);

        assertThat(validator.validate(request)).anyMatch(v -> "reason".equals(v.getPropertyPath().toString()));
        assertThat(validator.validate(action)).anyMatch(v -> "reason".equals(v.getPropertyPath().toString()));
    }

    @Test
    void auditWritersRejectReasonLongerThan500BeforeSave() {
        PricingChangeAuditRepository pricingRepository = mock(PricingChangeAuditRepository.class);
        PricingAuditWriter pricingWriter = new PricingAuditWriter(pricingRepository);
        assertThatThrownBy(() -> pricingWriter.record("merchant-1", null, "product-1", "PIECE",
                "MERCHANT_BASE", "UPDATE", "member-1", BigDecimal.ONE, BigDecimal.TEN, "VND",
                (LocalDateTime) null, null, "x".repeat(501)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo("PRICING_REASON_INVALID");
        verifyNoInteractions(pricingRepository);

        PromotionChangeAuditRepository promotionRepository = mock(PromotionChangeAuditRepository.class);
        PromotionAuditWriter promotionWriter = new PromotionAuditWriter(promotionRepository);
        assertThatThrownBy(() -> promotionWriter.record("merchant-1", "promotion-1", "CANCEL",
                "member-1", null, null, null, "x".repeat(501), "correlation-1"))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo("PROMOTION_REASON_INVALID");
        verifyNoInteractions(promotionRepository);
    }

    @Test
    void priceHistoryRejectsReasonLongerThan255BeforeSave() {
        ProductPriceHistoryRepository repository = mock(ProductPriceHistoryRepository.class);
        PriceHistoryService service = new PriceHistoryService(repository, new ObjectMapper());

        assertThatThrownBy(() -> service.recordHistory(PriceScope.MERCHANT_PRODUCT, "product-1", "merchant-1",
                null, "product-1", null, PriceChangeType.UPDATED, BigDecimal.ONE, BigDecimal.TEN,
                null, null, null, null, "x".repeat(256), "member-1", LocalDateTime.now()))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo("PRICING_REASON_INVALID");
        verifyNoInteractions(repository);
    }
}
