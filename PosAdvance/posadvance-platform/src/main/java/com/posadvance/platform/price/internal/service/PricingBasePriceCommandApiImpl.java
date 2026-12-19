package com.posadvance.platform.price.internal.service;

import java.math.BigDecimal;
import java.util.Locale;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.price.api.PricingBasePriceCommandApi;
import com.posadvance.platform.price.internal.entity.MerchantProductBasePrice;
import com.posadvance.platform.price.internal.entity.StoreProductBasePrice;
import com.posadvance.platform.price.internal.enums.PricingMode;
import com.posadvance.platform.price.internal.repository.MerchantProductBasePriceRepository;
import com.posadvance.platform.price.internal.repository.StoreProductBasePriceRepository;

import lombok.RequiredArgsConstructor;

/**
 * Cài đặt {@link PricingBasePriceCommandApi} (Đợt 4 Commit 2b):
 * một nguồn giá duy nhất merchant/store base, không ghi
 * product_selling_unit_prices. Caller đã khóa Product FOR SHARE;
 * ở đây lấy advisory lock Pricing theo scope rồi upsert + audit
 * cùng transaction, va chạm unique lúc flush map 409.
 */
@Service
@RequiredArgsConstructor
public class PricingBasePriceCommandApiImpl implements PricingBasePriceCommandApi {

    private final MerchantProductBasePriceRepository merchantPrices;
    private final StoreProductBasePriceRepository storePrices;
    private final PricingWriteSupport writeSupport;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private PricingAuditWriter pricingAuditWriter;

    @Override
    @Transactional
    public BasePriceResult upsertBasePrice(String merchantId, String storeId,
            String productId, String unitCode, BigDecimal price,
            String currencyCode, String actorMembershipId,
            String contextType, String contextId, String reason) {
        if (merchantId == null || merchantId.isBlank()
                || productId == null || productId.isBlank()
                || unitCode == null || unitCode.isBlank()) {
            throw new BusinessException(
                    "Thiếu Chuỗi Kinh Doanh/sản phẩm/đơn vị khi ghi giá.",
                    HttpStatus.BAD_REQUEST, "PRICE_KEY_REQUIRED");
        }
        PricingWriteSupport.requirePrice(price);
        String merchant = merchantId.trim();
        String store = storeId == null || storeId.isBlank() ? null : storeId.trim();
        String product = productId.trim();
        String unit = unitCode.trim().toUpperCase(Locale.ROOT);
        String currency = currencyCode == null || currencyCode.isBlank()
                ? "VND" : currencyCode.trim().toUpperCase(Locale.ROOT);

        writeSupport.advisoryLock(merchant, store, product, unit);
        try {
            if (store == null) {
                MerchantProductBasePrice entity = merchantPrices
                        .findByMerchantIdAndProductIdAndUnitCode(merchant, product, unit)
                        .orElse(null);
                boolean created = entity == null;
                BigDecimal oldPrice = created ? null : entity.getBaseSalePrice();
                if (created) {
                    entity = MerchantProductBasePrice.builder()
                            .merchantId(merchant).merchantProductId(product)
                            .productId(product).unitCode(unit)
                            .baseSalePrice(price).currencyCode(currency)
                            .pricingMode(PricingMode.MANUAL).status("ACTIVE")
                            .updatedByMembershipId(actorMembershipId).build();
                } else {
                    entity.setProductId(product);
                    entity.setUnitCode(unit);
                    entity.setBaseSalePrice(price);
                    entity.setCurrencyCode(currency);
                    entity.setPricingMode(PricingMode.MANUAL);
                    entity.setStatus("ACTIVE");
                    entity.setUpdatedByMembershipId(actorMembershipId);
                }
                MerchantProductBasePrice saved = merchantPrices.saveAndFlush(entity);
                audit(merchant, null, product, unit, "MERCHANT_BASE",
                        created ? "CREATE" : "UPDATE", actorMembershipId,
                        oldPrice, price, currency, reason, contextType, contextId);
                return new BasePriceResult(saved.getId(), merchant, null, product, unit,
                        saved.getBaseSalePrice(), saved.getCurrencyCode(),
                        saved.getVersion() == null ? 0L : saved.getVersion(), created);
            }
            StoreProductBasePrice entity = storePrices
                    .findByMerchantIdAndStoreIdAndProductIdAndUnitCode(
                            merchant, store, product, unit)
                    .orElse(null);
            boolean created = entity == null;
            BigDecimal oldPrice = created ? null : entity.getBaseSalePrice();
            if (created) {
                entity = StoreProductBasePrice.builder()
                        .merchantId(merchant).storeId(store)
                        .merchantProductId(product).productId(product).unitCode(unit)
                        .baseSalePrice(price).currencyCode(currency).status("ACTIVE")
                        .updatedByMembershipId(actorMembershipId).build();
            } else {
                entity.setProductId(product);
                entity.setUnitCode(unit);
                entity.setBaseSalePrice(price);
                entity.setCurrencyCode(currency);
                entity.setStatus("ACTIVE");
                entity.setUpdatedByMembershipId(actorMembershipId);
            }
            StoreProductBasePrice saved = storePrices.saveAndFlush(entity);
            audit(merchant, store, product, unit, "STORE_BASE",
                    created ? "CREATE" : "UPDATE", actorMembershipId,
                    oldPrice, price, currency, reason, contextType, contextId);
            return new BasePriceResult(saved.getId(), merchant, store, product, unit,
                    saved.getBaseSalePrice(), saved.getCurrencyCode(),
                    saved.getVersion() == null ? 0L : saved.getVersion(), created);
        } catch (DataIntegrityViolationException ex) {
            throw PricingWriteSupport.mapFlushConflict(ex, false, null, null);
        }
    }

    private void audit(String merchantId, String storeId, String productId,
            String unitCode, String tier, String action, String actor,
            BigDecimal oldPrice, BigDecimal newPrice, String currency,
            String reason, String contextType, String contextId) {
        if (pricingAuditWriter != null) {
            pricingAuditWriter.record(merchantId, storeId, productId, unitCode,
                    tier, action, actor, oldPrice, newPrice, currency,
                    (java.time.LocalDateTime) null, null, reason,
                    contextType, contextId, null);
        }
    }
}
