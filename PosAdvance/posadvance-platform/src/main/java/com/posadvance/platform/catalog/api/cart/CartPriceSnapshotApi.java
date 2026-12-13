package com.posadvance.platform.catalog.api.cart;

import com.posadvance.platform.catalog.api.dto.PriceQuoteResponse;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Frozen Cart price snapshot/evaluation contract. Implementations must
 * verify POS permission, Merchant/Store scope and Cart line authority before
 * reading or freezing evidence, and must preserve the quote snapshot rather
 * than silently repricing from live data.
 */
public interface CartPriceSnapshotApi {

    Snapshot freeze(Line line);

    Snapshot requireFrozen(Line line);

    Evaluation evaluate(Line line, long revision);

    Evaluation requireEvaluation(Line line, long revision);

    Evaluation requireCheckoutEvaluation(Line line, long revision);

    record Line(
            String cartId,
            String lineId,
            String merchantId,
            String storeId,
            String productId,
            BigDecimal quantity,
            Long cartVersion) {
    }

    record Snapshot(
            String snapshotId,
            Line line,
            String unitCode,
            Instant issuedAt,
            PriceQuoteResponse quote) {
    }

    record Evaluation(
            String id,
            String snapshotId,
            Line line,
            long quantityRevision,
            String unitCode,
            Instant evaluatedAt,
            PriceQuoteResponse quote) {
    }
}
