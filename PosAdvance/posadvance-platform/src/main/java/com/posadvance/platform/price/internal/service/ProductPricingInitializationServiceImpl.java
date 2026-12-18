package com.posadvance.platform.price.internal.service;

import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;

import com.posadvance.platform.catalog.api.product.ProductPricingInitializationApi;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.price.internal.entity.MerchantProductBasePrice;
import com.posadvance.platform.price.internal.entity.StoreProductBasePrice;
import com.posadvance.platform.price.internal.entity.SystemProductBasePrice;
import com.posadvance.platform.price.internal.enums.PricingMode;
import com.posadvance.platform.price.internal.repository.MerchantProductBasePriceRepository;
import com.posadvance.platform.price.internal.repository.StoreProductBasePriceRepository;
import com.posadvance.platform.price.internal.repository.SystemProductBasePriceRepository;

import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.HashSet;
import java.util.Comparator;
import java.util.Locale;
import java.math.RoundingMode;
import java.util.stream.Collectors;

@Slf4j
@Service
public class ProductPricingInitializationServiceImpl implements ProductPricingInitializationApi {

    private final SystemProductBasePriceRepository systemProductBasePriceRepository;
    private final MerchantProductBasePriceRepository merchantProductBasePriceRepository;
    private final StoreProductBasePriceRepository storeProductBasePriceRepository;
    private final org.springframework.beans.factory.ObjectProvider<com.posadvance.platform.product.api.ProductApi> productApiProvider;

    /**
     * Lấy bean ProductApi thật do module sở hữu cung cấp.
     *
     * <p>
     * BLOCKED_DECISION: contract này chưa có implementation đã chốt nguồn
     * dữ liệu/tenant scope, nên consumer chỉ giữ ObjectProvider để Spring
     * context khởi động được. Thiếu bean (hoặc có nhiều bean) thì dừng ngay
     * tại điểm dùng với lỗi 503 PRODUCT_PROVIDER_UNAVAILABLE: không trả dữ liệu
     * giả, không bỏ qua
     * kiểm tra tenant/permission và không để NullPointerException che lỗi.
     * Khi module sở hữu có implementation thật, helper này tự nhận bean đó.
     * </p>
     */
    private com.posadvance.platform.product.api.ProductApi productApi() {
        com.posadvance.platform.product.api.ProductApi provider = productApiProvider == null ? null
                : productApiProvider.getIfUnique();
        if (provider == null) {
            throw new BusinessException("PRODUCT_PROVIDER_UNAVAILABLE", HttpStatus.SERVICE_UNAVAILABLE);
        }
        return provider;
    }

    private final MerchantQueryApi merchants;

    public ProductPricingInitializationServiceImpl(SystemProductBasePriceRepository systemProductBasePriceRepository,
            MerchantProductBasePriceRepository merchantProductBasePriceRepository,
            StoreProductBasePriceRepository storeProductBasePriceRepository,
            org.springframework.beans.factory.ObjectProvider<com.posadvance.platform.product.api.ProductApi> productApi,
            MerchantQueryApi merchants) {
        this.systemProductBasePriceRepository = systemProductBasePriceRepository;
        this.merchantProductBasePriceRepository = merchantProductBasePriceRepository;
        this.storeProductBasePriceRepository = storeProductBasePriceRepository;
        this.productApiProvider = productApi;
        this.merchants = merchants;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<String, SystemProductPriceSummary> getSystemBasePrices(Collection<String> productIds) {
        if (productIds == null || productIds.isEmpty()) {
            return Collections.emptyMap();
        }

        List<SystemProductBasePrice> prices = systemProductBasePriceRepository
                .findByProductIdInAndStatus(productIds, "ACTIVE");

        return prices.stream().collect(Collectors.toMap(
                SystemProductBasePrice::getProductId,
                p -> new SystemProductPriceSummary(
                        p.getProductId(),
                        p.getBaseSalePrice(),
                        p.getCurrencyCode(),
                        p.getVersion()),
                (a, b) -> a));
    }

    // Trusted Product SPI: caller owns authorization and the Product creation
    // transaction.
    @Override
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public void initializeMerchantBasePrices(String merchantId, List<ProductBasePriceInitItem> items) {
        if (items == null)
            throw invalid("PRICE_INIT_INVALID_BATCH");
        var commands = items.stream().map(item -> {
            if (item == null)
                throw invalid("PRICE_INIT_INVALID_ITEM");
            return new InitMerchantPriceCommand(item.merchantProductId(), item.baseSalePrice(), item.currencyCode(),
                    null);
        }).toList();
        initializeBatch(merchantId, commands);
    }

    @Override
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public void initializeMerchantPricesWithAudit(String merchantId, List<InitMerchantPriceCommand> commands) {
        initializeBatch(merchantId, commands);
    }

    private void initializeBatch(String merchantId, List<InitMerchantPriceCommand> commands) {
        requireId(merchantId);
        if (commands == null)
            throw invalid("PRICE_INIT_INVALID_BATCH");
        var seen = new HashSet<String>();
        for (var cmd : commands) {
            if (cmd == null)
                throw invalid("PRICE_INIT_INVALID_ITEM");
            requireId(cmd.merchantProductId());
            if (!seen.add(cmd.merchantProductId()))
                throw conflict();
            validateTarget(merchantId, null, cmd.merchantProductId());
            amount(cmd.baseSalePrice());
            currency(cmd.currencyCode());
            if (merchantProductBasePriceRepository.existsByMerchantIdAndMerchantProductId(merchantId,
                    cmd.merchantProductId()))
                throw conflict();
        }
        var rows = commands.stream().sorted(Comparator.comparing(InitMerchantPriceCommand::merchantProductId))
                .map(cmd -> MerchantProductBasePrice.builder().merchantId(merchantId)
                        .merchantProductId(cmd.merchantProductId()).baseSalePrice(amount(cmd.baseSalePrice()))
                        .currencyCode(currency(cmd.currencyCode())).pricingMode(PricingMode.MANUAL)
                        .updatedByMembershipId(cmd.updatedByMembershipId()).status("ACTIVE").build())
                .toList();
        if (!rows.isEmpty())
            merchantProductBasePriceRepository.saveAllAndFlush(rows);
    }

    @Override
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public void createInitialPrice(String merchantId, CreateInitialPriceCommand command) {
        if (command == null || command.baseSalePrice() == null)
            throw invalid("PRICE_INIT_REQUIRED");
        requireId(merchantId);
        requireId(command.merchantProductId());
        String storeId = command.storeId();
        if (storeId != null)
            requireId(storeId);
        var price = amount(command.baseSalePrice());
        var code = currency(command.currencyCode());
        PricingMode mode = PricingMode.MANUAL;

        // if (command.pricingMode() != null && !command.pricingMode().isBlank()) {
        // try { mode =
        // PricingMode.valueOf(command.pricingMode().toUpperCase(Locale.ROOT)); }
        // catch (IllegalArgumentException ex) { throw
        // invalid("PRICE_INIT_INVALID_MODE"); }
        // }

        validateTarget(merchantId, storeId, command.merchantProductId());
        if (storeId != null) {
            if (mode != PricingMode.MANUAL)
                throw invalid("STORE_PRICE_INIT_MANUAL_ONLY");
            if (storeProductBasePriceRepository.existsByMerchantIdAndStoreIdAndMerchantProductId(merchantId, storeId,
                    command.merchantProductId()))
                throw conflict();
            storeProductBasePriceRepository.saveAndFlush(StoreProductBasePrice.builder()
                    .merchantId(merchantId).storeId(storeId).merchantProductId(command.merchantProductId())
                    .baseSalePrice(price).currencyCode(code).status("ACTIVE")
                    .updatedByMembershipId(command.updatedByMembershipId()).build());
        } else {
            if (merchantProductBasePriceRepository.existsByMerchantIdAndMerchantProductId(merchantId,
                    command.merchantProductId()))
                throw conflict();
            merchantProductBasePriceRepository.saveAndFlush(MerchantProductBasePrice.builder()
                    .merchantId(merchantId).merchantProductId(command.merchantProductId()).baseSalePrice(price)
                    .currencyCode(code).pricingMode(mode).status("ACTIVE")
                    .updatedByMembershipId(command.updatedByMembershipId()).build());
        }
    }

    private void validateTarget(String merchantId, String storeId, String productId) {
        if (storeId != null && !merchants.isStoreActive(merchantId, storeId))
            throw invalid("PRICE_INIT_INVALID_STORE");
        var product = productApi().getProductSummary(merchantId, productId)
                .orElseThrow(() -> invalid("PRICE_INIT_INVALID_PRODUCT"));
        if (!merchantId.equals(product.merchantId()) || !productId.equals(product.productId()) ||
                (product.storeId() != null && !product.storeId().equals(storeId)))
            throw invalid("PRICE_INIT_INVALID_SCOPE");
    }

    private static BigDecimal amount(BigDecimal value) {
        if (value == null || value.signum() <= 0)
            throw invalid("PRICE_INIT_INVALID_AMOUNT");
        try {
            var scaled = value.setScale(4, RoundingMode.UNNECESSARY);
            if (scaled.precision() > 19)
                throw invalid("PRICE_INIT_AMOUNT_OVERFLOW");
            return scaled;
        } catch (ArithmeticException ex) {
            throw invalid("PRICE_INIT_INVALID_SCALE");
        }
    }

    private static String currency(String code) {
        String normalized = code == null ? "VND" : code.toUpperCase(Locale.ROOT);
        if (!normalized.matches("[A-Z]{3}"))
            throw invalid("PRICE_INIT_INVALID_CURRENCY");
        try {
            java.util.Currency.getInstance(normalized);
        } catch (IllegalArgumentException ex) {
            throw invalid("PRICE_INIT_INVALID_CURRENCY");
        }
        return normalized;
    }

    private static void requireId(String id) {
        if (id == null || id.isBlank())
            throw invalid("PRICE_INIT_INVALID_ID");
    }

    private static BusinessException invalid(String code) {
        return new BusinessException(code, HttpStatus.BAD_REQUEST);
    }

    private static BusinessException conflict() {
        return new BusinessException("PRICE_INIT_ALREADY_EXISTS", HttpStatus.CONFLICT);
    }
}
