package com.posadvance.platform.inventory.internal.inventory.service;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.inventory.api.dto.PosSaleRevertRequest;
import com.posadvance.platform.inventory.internal.inventory.entity.InventoryMovement;
import com.posadvance.platform.inventory.internal.inventory.enums.MovementType;
import org.springframework.http.HttpStatus;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;

/** Plans physical stock compensation exclusively against immutable, locked SALE evidence. */
final class SaleReversalLedger {
    private SaleReversalLedger() {}
    record Entry(InventoryMovement sale, BigDecimal quantity, String key) {}

    static List<Entry> plan(List<InventoryMovement> sales, List<InventoryMovement> history,
                            PosSaleRevertRequest request) {
        Map<String, InventoryMovement> originals = new LinkedHashMap<>();
        Map<String, BigDecimal> remaining = new LinkedHashMap<>();
        Map<String, BigDecimal> own = new HashMap<>();
        for (var sale : sales) {
            if (sale.getId() == null || sale.getQuantityDelta() == null || sale.getQuantityDelta().signum() >= 0
                    || sale.getUnitCost() == null || sale.getUnitCost().signum() < 0) {
                throw invalid("COST_OR_SALE_EVIDENCE_UNAVAILABLE");
            }
            if (originals.put(sale.getId(), sale) != null) throw invalid("DUPLICATE_SALE_EVIDENCE");
            remaining.put(sale.getId(), sale.getQuantityDelta().negate());
        }
        for (var returned : history) {
            if (returned.getMovementType() != MovementType.SALE_RETURN) continue;
            positive(returned.getQuantityDelta());
            InventoryMovement sale;
            if (returned.getReversalOfMovementId() != null) {
                sale = originals.get(returned.getReversalOfMovementId());
                if (sale == null || !Objects.equals(sale.getMerchantProductId(), returned.getMerchantProductId())
                        || !Objects.equals(sale.getSourceLineId(), returned.getSourceLineId())
                        || returned.getUnitCost() == null || sale.getUnitCost().compareTo(returned.getUnitCost()) != 0)
                    throw invalid("INVALID_RETURN_LINK_OR_COST");
            } else {
                // Legacy rows lack the link: infer only when evidence is unambiguous. Never backfill history.
                sale = uniqueMatch(sales, returned.getMerchantProductId(), returned.getSourceLineId());
            }
            String id = sale.getId();
            boolean sameOperation = Objects.equals(key(request.getIdempotencyKey(), id), returned.getIdempotencyKey())
                    || Objects.equals(request.getIdempotencyKey() + "_REVERT_"
                        + (returned.getSourceLineId() == null ? returned.getMerchantProductId() : returned.getSourceLineId()),
                        returned.getIdempotencyKey());
            if (sameOperation) own.merge(id, returned.getQuantityDelta(), BigDecimal::add);
            else remaining.compute(id, (k, q) -> q.subtract(returned.getQuantityDelta()));
        }
        for (var e : remaining.entrySet()) {
            if (e.getValue().signum() < 0 || own.getOrDefault(e.getKey(), BigDecimal.ZERO).compareTo(e.getValue()) > 0)
                throw invalid("EXCEEDS_DEDUCTED_QTY");
        }
        Map<String, BigDecimal> requested = new LinkedHashMap<>();
        if (request.getItems() == null || request.getItems().isEmpty()) {
            remaining.forEach((id, qty) -> { if (qty.signum() > 0) requested.put(id, qty); });
        } else {
            for (var item : request.getItems()) {
                if (item == null) throw invalid("INVALID_REVERT_ITEM");
                positive(item.getQuantity());
                var sale = uniqueMatch(sales, item.getMerchantProductId(), item.getOrderItemId());
                requested.merge(sale.getId(), item.getQuantity(), BigDecimal::add);
            }
        }
        if (!own.isEmpty()) {
            if (own.size() != requested.size() || requested.entrySet().stream()
                    .anyMatch(e -> !own.containsKey(e.getKey()) || own.get(e.getKey()).compareTo(e.getValue()) != 0))
                throw invalid("IDEMPOTENCY_CONFLICT");
            return List.of();
        }
        List<Entry> result = new ArrayList<>();
        requested.forEach((id, qty) -> {
            if (qty.compareTo(remaining.get(id)) > 0) throw invalid("EXCEEDS_DEDUCTED_QTY");
            result.add(new Entry(originals.get(id), qty, key(request.getIdempotencyKey(), id)));
        });
        // Different orders may share balances: acquire their row locks in the same order.
        result.sort(Comparator.comparing((Entry e) -> e.sale().getMerchantProductId())
                .thenComparing(e -> e.sale().getId()));
        return result;
    }

    private static InventoryMovement uniqueMatch(List<InventoryMovement> sales, String product, String line) {
        var matches = sales.stream().filter(s -> Objects.equals(product, s.getMerchantProductId())
                && (line == null || Objects.equals(line, s.getSourceLineId()))).toList();
        if (matches.size() != 1) throw invalid("MISSING_OR_AMBIGUOUS_ORIGINAL_SALE: Supply original order item identity");
        return matches.getFirst();
    }

    private static void positive(BigDecimal qty) {
        if (qty == null || qty.signum() <= 0 || qty.stripTrailingZeros().scale() > 4)
            throw invalid("INVALID_REVERT_QUANTITY");
    }

    static String key(String root, String saleId) {
        try {
            return "POS_RETURN_" + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest((root.length() + ":" + root + saleId).getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
    private static BusinessException invalid(String message) {
        return new BusinessException(message, HttpStatus.BAD_REQUEST);
    }
}
