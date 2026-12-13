package com.posadvance.platform.order.internal.service.snapshot;

import com.posadvance.platform.accounting.api.tax.TaxCalculationStatus;
import com.posadvance.platform.accounting.api.tax.TaxQuoteLineResult;
import com.posadvance.platform.accounting.api.tax.TaxQuoteResult;
import com.posadvance.platform.order.internal.entity.Order;
import com.posadvance.platform.order.internal.enums.OrderStatus;
import com.posadvance.platform.order.internal.exception.OrderInvalidStateException;
import com.posadvance.platform.order.internal.exception.TaxQuoteExpiredException;
import com.posadvance.platform.order.internal.repository.OrderRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class OrderSnapshotPersistenceService {

    private final OrderRepository orderRepository;
    private final OrderSnapshotMapper snapshotMapper;

    /**
     * Ingests and persists an immutable Tax Quote Snapshot onto an Order.
     * Enforces strict validation, identity verification, financial totals conservation,
     * temporal rule validity, and finalization immutability.
     */
    @Transactional
    public Order persistTaxSnapshot(UUID orderId, TaxQuoteResult quoteResult) {
        if (orderId == null) {
            throw new IllegalArgumentException("orderId must not be null");
        }
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new IllegalArgumentException("Order not found: " + orderId));

        return persistTaxSnapshot(order, quoteResult);
    }

    /**
     * Ingests and persists an immutable Tax Quote Snapshot onto an existing Order entity.
     */
    @Transactional
    public Order persistTaxSnapshot(Order order, TaxQuoteResult quoteResult) {
        if (order == null) {
            throw new IllegalArgumentException("Order must not be null");
        }
        if (quoteResult == null) {
            throw new IllegalArgumentException("TaxQuoteResult must not be null");
        }

        // 1. Immutability Check: Order must not be in a finalized/frozen/completed/paid state
        if (order.getStatus() != null && (order.getStatus().isFinanciallyFinalized()
                || order.getStatus() == OrderStatus.PENDING_PAYMENT
                || order.getStatus() == OrderStatus.AWAITING_PAYMENT
                || order.getStatus().isTerminal())) {
            log.error("Rejected snapshot modification on finalized order {} in status {}", order.getId(), order.getStatus());
            throw new OrderInvalidStateException("Cannot modify or attach tax snapshot to finalized order " +
                    order.getId() + " in status " + order.getStatus());
        }

        // 2. Calculation Status Verification
        TaxCalculationStatus status = quoteResult.getCalculationStatus();
        if (status != TaxCalculationStatus.CALCULATED && status != TaxCalculationStatus.COMPUTED) {
            log.error("Rejected tax snapshot with invalid calculation status: {}", status);
            throw new IllegalArgumentException("Cannot persist tax snapshot with status: " + status +
                    ". Only CALCULATED or COMPUTED statuses are permitted for active checkout.");
        }

        // 3. Identity Verification: Merchant & Store must match
        if (order.getMerchantId() != null && !Objects.equals(order.getMerchantId(), quoteResult.getMerchantId())) {
            throw new IllegalArgumentException("Merchant ID mismatch: Order merchant=" + order.getMerchantId() +
                    ", Quote merchant=" + quoteResult.getMerchantId());
        }
        if (order.getStoreId() != null && quoteResult.getStoreId() != null &&
                !Objects.equals(order.getStoreId(), quoteResult.getStoreId())) {
            throw new IllegalArgumentException("Store ID mismatch: Order store=" + order.getStoreId() +
                    ", Quote store=" + quoteResult.getStoreId());
        }

        // 4. Temporal Rule Validity Check: Applied rules must not be expired relative to taxPointAt
        Instant taxPoint = quoteResult.getTaxPointAt() != null ? quoteResult.getTaxPointAt() : Instant.now();
        if (quoteResult.getLines() != null) {
            for (TaxQuoteLineResult line : quoteResult.getLines()) {
                if (line.getEffectiveTo() != null && taxPoint.isAfter(line.getEffectiveTo())) {
                    log.error("Rejected tax snapshot: Applied rule '{}' expired at {} which is prior to taxPointAt {}",
                            line.getRuleId(), line.getEffectiveTo(), taxPoint);
                    throw new TaxQuoteExpiredException("Applied tax rule '" + line.getRuleId() +
                            "' expired at " + line.getEffectiveTo() + ", which is before taxPointAt " + taxPoint);
                }
                if (line.getEffectiveFrom() != null && taxPoint.isBefore(line.getEffectiveFrom())) {
                    log.error("Rejected tax snapshot: Applied rule '{}' not yet effective until {}",
                            line.getRuleId(), line.getEffectiveFrom());
                    throw new IllegalArgumentException("Applied tax rule '" + line.getRuleId() +
                            "' is not effective until " + line.getEffectiveFrom() + ", which is after taxPointAt " + taxPoint);
                }
            }
        }

        // 5. Financial Totals & Invariants Verification
        BigDecimal quoteTotalPayable = quoteResult.getTotalPayableAmount();
        if (quoteTotalPayable == null) {
            throw new IllegalStateException("Quote totalPayableAmount must not be null");
        }

        // Verify Header Total Conservation: totalTaxableBase + totalVat + totalNonTaxable + totalOutsideScope == totalPayable
        BigDecimal base = quoteResult.getTotalTaxableBase() != null ? quoteResult.getTotalTaxableBase() : BigDecimal.ZERO;
        BigDecimal vat = quoteResult.getTotalVatAmount() != null ? quoteResult.getTotalVatAmount() : BigDecimal.ZERO;
        BigDecimal nonTax = quoteResult.getTotalNonTaxableAmount() != null ? quoteResult.getTotalNonTaxableAmount() : BigDecimal.ZERO;
        BigDecimal outside = quoteResult.getTotalOutsideScopeAmount() != null ? quoteResult.getTotalOutsideScopeAmount() : BigDecimal.ZERO;

        BigDecimal sumHeaderComponents = base.add(vat).add(nonTax).add(outside);
        if (sumHeaderComponents.compareTo(quoteTotalPayable) != 0) {
            throw new IllegalStateException("Tax snapshot financial imbalance: Base(" + base + ") + VAT(" + vat +
                    ") + NonTaxable(" + nonTax + ") + OutsideScope(" + outside + ") = " + sumHeaderComponents +
                    " does not match totalPayableAmount (" + quoteTotalPayable + ")");
        }

        // Verify Order TotalAmount vs Quote TotalPayable
        if (order.getTotalAmount() != null && order.getTotalAmount().compareTo(quoteTotalPayable) != 0) {
            throw new IllegalStateException("Order totalAmount (" + order.getTotalAmount() +
                    ") does not match TaxQuote totalPayableAmount (" + quoteTotalPayable + ")");
        }

        // Verify Line Totals match Header Totals
        if (quoteResult.getLines() != null && !quoteResult.getLines().isEmpty()) {
            BigDecimal sumLinePayables = quoteResult.getLines().stream()
                    .map(TaxQuoteLineResult::getLinePayable)
                    .filter(Objects::nonNull)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);

            if (sumLinePayables.compareTo(quoteTotalPayable) != 0) {
                throw new IllegalStateException("Sum of line payables (" + sumLinePayables +
                        ") does not match total payable amount (" + quoteTotalPayable + ")");
            }
        }

        // 6. Build and attach immutable snapshot
        OrderTaxSnapshot snapshot = snapshotMapper.buildSnapshot(order, quoteResult);
        snapshotMapper.applySnapshotToEntities(order, quoteResult, snapshot);

        // 7. Save through JPA
        Order savedOrder = orderRepository.save(order);
        log.info("Successfully persisted immutable Tax Snapshot version={} for order={}",
                snapshot.getSchemaVersion(), savedOrder.getId());

        return savedOrder;
    }
}
