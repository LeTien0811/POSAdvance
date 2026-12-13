package com.posadvance.platform.order.internal.service.snapshot;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.posadvance.platform.accounting.api.tax.TaxQuoteLineResult;
import com.posadvance.platform.accounting.api.tax.TaxQuoteResult;
import com.posadvance.platform.order.internal.entity.Order;
import com.posadvance.platform.order.internal.entity.OrderItem;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.*;

@Component
public class OrderSnapshotMapper {

    private final ObjectMapper objectMapper;

    public OrderSnapshotMapper() {
        this.objectMapper = new ObjectMapper();
        this.objectMapper.registerModule(new JavaTimeModule());
    }

    public OrderTaxSnapshot buildSnapshot(Order order, TaxQuoteResult quoteResult) {
        if (order == null || quoteResult == null) {
            throw new IllegalArgumentException("Order and TaxQuoteResult must not be null");
        }

        List<OrderItemMoneySnapshot> lineSnapshots = new ArrayList<>();
        Map<OrderItem, TaxQuoteLineResult> resolved = resolveQuoteLines(order, quoteResult);

        if (order.getItems() != null) {
            for (OrderItem item : order.getItems()) {
                String lineKey = item.getId() != null ? item.getId().toString() : item.getVariantId();
                TaxQuoteLineResult ql = resolved.get(item);

                OrderItemMoneySnapshot.OrderItemMoneySnapshotBuilder lineBuilder = OrderItemMoneySnapshot.builder()
                        .lineId(lineKey)
                        .merchantProductId(item.getMerchantProductId())
                        .variantId(item.getVariantId())
                        .sku(item.getSku())
                        .productName(item.getProductName())
                        .quantity(item.getQuantity())
                        .unitPrice(item.getUnitPrice())
                        .lineGross(item.getLineTotal())
                        .allocatedDiscount(item.getAllocatedOrderDiscount() != null ? item.getAllocatedOrderDiscount() : BigDecimal.ZERO);

                if (ql != null) {
                    lineBuilder.taxCategory(ql.getTaxCategory() != null ? ql.getTaxCategory().name() : null)
                            .taxRateCode(ql.getTaxRateCode())
                            .vatRate(ql.getVatRate())
                            .taxableBase(ql.getTaxableBase())
                            .vatAmount(ql.getVatAmount())
                            .nonTaxableAmount(ql.getNonTaxableAmount())
                            .outsideScopeAmount(ql.getOutsideScopeAmount())
                            .isTaxInclusive(ql.getIsTaxInclusive())
                            .linePayable(ql.getLinePayable())
                            .ruleId(ql.getRuleId())
                            .ruleVersion(ql.getRuleVersion())
                            .legalReference(ql.getLegalReference())
                            .legalProvisionRefs(ql.getLegalProvisionRefs())
                            .roundingEvidence(ql.getRoundingEvidence());
                }

                lineSnapshots.add(lineBuilder.build());
            }
        }

        TaxAuditMetadata audit = TaxAuditMetadata.builder()
                .evaluator("PosAdvance Accounting Tax Core Engine")
                .policyVersion(quoteResult.getPolicyVersion())
                .profileVersion(quoteResult.getTaxpayerProfileVersion())
                .calculationMethod(quoteResult.getCalculationMethod() != null ? quoteResult.getCalculationMethod().name() : null)
                .roundingPolicyVersion(quoteResult.getRoundingPolicy() != null ? quoteResult.getRoundingPolicy().name() : "PER_LINE_HALF_UP")
                .quoteAt(quoteResult.getQuoteAt())
                .taxPointAt(quoteResult.getTaxPointAt())
                .rulesAppliedCount(quoteResult.getLines() != null ? quoteResult.getLines().size() : 0)
                .legalNotice("Statutory VAT determination under Law 48/2024/QH15. Immutable audit snapshot.")
                .build();

        return OrderTaxSnapshot.builder()
                .schemaVersion(OrderTaxSnapshot.CURRENT_SCHEMA_VERSION)
                .quoteId(quoteResult.getQuoteId())
                .orderId(order.getId() != null ? order.getId().toString() : null)
                .merchantId(order.getMerchantId())
                .storeId(order.getStoreId())
                .taxpayerProfileVersion(quoteResult.getTaxpayerProfileVersion())
                .taxPolicyVersion(quoteResult.getPolicyVersion())
                .calculationMethod(quoteResult.getCalculationMethod() != null ? quoteResult.getCalculationMethod().name() : null)
                .calculationStatus(quoteResult.getCalculationStatus() != null ? quoteResult.getCalculationStatus().name() : null)
                .roundingPolicy(quoteResult.getRoundingPolicy() != null ? quoteResult.getRoundingPolicy().name() : null)
                .currency("VND")
                .quoteAt(quoteResult.getQuoteAt())
                .taxPointAt(quoteResult.getTaxPointAt())
                .totalTaxableBase(quoteResult.getTotalTaxableBase())
                .totalVatAmount(quoteResult.getTotalVatAmount())
                .totalNonTaxableAmount(quoteResult.getTotalNonTaxableAmount())
                .totalOutsideScopeAmount(quoteResult.getTotalOutsideScopeAmount())
                .totalOrderDiscount(order.getTotalOrderDiscount() != null ? order.getTotalOrderDiscount() : BigDecimal.ZERO)
                .totalPayableAmount(quoteResult.getTotalPayableAmount())
                .roundingDifference(quoteResult.getRoundingDifference())
                .lines(lineSnapshots)
                .taxBreakdowns(quoteResult.getTaxBreakdowns())
                .auditMetadata(audit)
                .build();
    }

    public void applySnapshotToEntities(Order order, TaxQuoteResult quoteResult, OrderTaxSnapshot snapshot) {
        Map<OrderItem, TaxQuoteLineResult> resolved = resolveQuoteLines(order, quoteResult);
        order.setTotalTaxableBase(snapshot.getTotalTaxableBase());
        order.setTotalVatAmount(snapshot.getTotalVatAmount());
        order.setTotalNonTaxableAmount(snapshot.getTotalNonTaxableAmount());
        order.setTotalOutsideScopeAmount(snapshot.getTotalOutsideScopeAmount());
        order.setTaxPolicyVersion(snapshot.getTaxPolicyVersion());
        order.setTaxpayerProfileVersion(snapshot.getTaxpayerProfileVersion());
        order.setTaxCalculationMethod(snapshot.getCalculationMethod());
        order.setTaxCalculationStatus(snapshot.getCalculationStatus());
        order.setTaxPointAt(snapshot.getTaxPointAt());
        order.setSnapshotVersion(snapshot.getSchemaVersion());

        // Header priceIncludesTax: true if any line is inclusive or if all lines are inclusive
        if (quoteResult.getLines() != null && !quoteResult.getLines().isEmpty()) {
            boolean allInclusive = quoteResult.getLines().stream()
                    .allMatch(l -> Boolean.TRUE.equals(l.getIsTaxInclusive()));
            order.setPriceIncludesTax(allInclusive);
        }

        try {
            order.setTaxQuoteSnapshot(objectMapper.writeValueAsString(snapshot));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize OrderTaxSnapshot to JSONB", e);
        }

        // Apply line-level fields to order items
        if (order.getItems() != null && quoteResult.getLines() != null) {
            for (OrderItem item : order.getItems()) {
                TaxQuoteLineResult ql = resolved.get(item);

                if (ql != null) {
                    item.setTaxCategory(ql.getTaxCategory() != null ? ql.getTaxCategory().name() : null);
                    item.setTaxRateCode(ql.getTaxRateCode());
                    item.setVatRate(ql.getVatRate());
                    item.setTaxableBase(ql.getTaxableBase());
                    item.setVatAmount(ql.getVatAmount());
                    item.setNonTaxableAmount(ql.getNonTaxableAmount());
                    item.setOutsideScopeAmount(ql.getOutsideScopeAmount());
                    item.setPriceIncludesTax(ql.getIsTaxInclusive());
                    item.setTaxRuleId(ql.getRuleId());
                    item.setTaxRuleVersion(ql.getRuleVersion());
                    item.setLegalReference(ql.getLegalReference());
                    item.setRoundingEvidence(ql.getRoundingEvidence());
                }
            }
        }
    }

    private Map<OrderItem, TaxQuoteLineResult> resolveQuoteLines(Order order, TaxQuoteResult quote) {
        var items = order.getItems();
        var lines = quote.getLines();
        if (items == null || lines == null || items.size() != lines.size()) throw invalidLines();
        Map<String, TaxQuoteLineResult> byId = new HashMap<>();
        for (var line : lines) {
            if (line == null || line.getMerchantProductId() == null) throw invalidLines();
            if (line.getLineId() != null && byId.putIfAbsent(line.getLineId(), line) != null) throw invalidLines();
        }
        Map<OrderItem, TaxQuoteLineResult> resolved = new IdentityHashMap<>();
        Set<TaxQuoteLineResult> used = Collections.newSetFromMap(new IdentityHashMap<>());
        Set<String> itemIds = new HashSet<>();
        for (var item : items) {
            String id = item.getId() != null ? item.getId().toString() : item.getVariantId();
            if (id == null || !itemIds.add(id)) throw invalidLines();
            var line = byId.get(id);
            if (line == null) {
                // Legacy compatibility only when product identity is genuinely unambiguous on BOTH sides.
                var matches = lines.stream().filter(l -> Objects.equals(l.getMerchantProductId(), item.getMerchantProductId())).toList();
                long itemMatches = items.stream().filter(i -> Objects.equals(i.getMerchantProductId(), item.getMerchantProductId())).count();
                if (matches.size() != 1 || itemMatches != 1) throw invalidLines();
                line = matches.getFirst();
                // An existing exact line ID cannot be reassigned to a different item via product fallback.
                for (var other : items) {
                    String otherId = other.getId() != null ? other.getId().toString() : other.getVariantId();
                    if (other != item && Objects.equals(otherId, line.getLineId())) throw invalidLines();
                }
            }
            if (!Objects.equals(line.getMerchantProductId(), item.getMerchantProductId()) || !used.add(line)) throw invalidLines();
            resolved.put(item, line);
        }
        return resolved;
    }

    private static IllegalArgumentException invalidLines() {
        return new IllegalArgumentException("Tax quote lines must identify Order items uniquely and match their Product scope");
    }

    public OrderTaxSnapshot deserializeSnapshot(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, OrderTaxSnapshot.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to deserialize OrderTaxSnapshot from JSONB", e);
        }
    }
}

