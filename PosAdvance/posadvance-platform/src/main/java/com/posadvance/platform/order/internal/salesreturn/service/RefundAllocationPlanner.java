package com.posadvance.platform.order.internal.salesreturn.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * 6A-5b: phan bo so tien hoan da duyet theo tung phan thanh toan goc
 * (order_payment_allocations). Quy tac da chot:
 *  - Phan no duoc dieu chinh truoc phan tien (BCR-03), toi da phan no goc
 *    con lai sau cac case truoc.
 *  - Phan da thu hoan dung kenh goc (tien mat -> tien mat, chuyen khoan ->
 *    chuyen khoan thu cong), chia ti le theo phan con lai cua tung phan goc,
 *    du lam tron vao phan con lai lon nhat, khong vuot tran tung phan.
 *  - Tong phan bo luon bang dung so da duyet; vuot tong thanh toan goc con
 *    lai thi chan, khong tu suy dien phuong thuc khac.
 */
public final class RefundAllocationPlanner {
    private RefundAllocationPlanner() {}

    public record Original(UUID allocationId, int sequenceNo, String method,
                           BigDecimal amount, BigDecimal priorRefunded) {
        BigDecimal remaining() {
            return amount.subtract(priorRefunded == null ? BigDecimal.ZERO : priorRefunded);
        }
    }

    public record Planned(UUID allocationId, int sequenceNo, String originalMethod,
                          String refundMethod, BigDecimal amount) {}

    public static String refundMethodFor(String originalMethod) {
        if (originalMethod == null) throw SalesReturnService.conflict("REFUND_ORIGINAL_METHOD_UNSUPPORTED");
        return switch (originalMethod) {
            case "DEBT" -> "DEBT_ADJUSTMENT";
            case "CASH" -> "CASH";
            case "MANUAL_TRANSFER", "TRANSFER", "BANK_TRANSFER", "CARD" -> "MANUAL_BANK_TRANSFER";
            default -> throw SalesReturnService.conflict("REFUND_ORIGINAL_METHOD_UNSUPPORTED");
        };
    }

    public static List<Planned> plan(BigDecimal approved, List<Original> originals) {
        if (approved == null || approved.signum() < 0 || approved.scale() > 4)
            throw SalesReturnService.bad("REFUND_AMOUNT_INVALID");
        if (approved.signum() == 0) return List.of();
        if (originals == null || originals.isEmpty())
            throw SalesReturnService.conflict("REFUND_ORIGINAL_PAYMENT_MISSING");
        var sorted = originals.stream().sorted(Comparator.comparingInt(Original::sequenceNo)).toList();
        BigDecimal totalRemaining = BigDecimal.ZERO;
        for (var o : sorted) {
            if (o.amount() == null || o.remaining().signum() < 0)
                throw SalesReturnService.conflict("REFUND_ALLOCATION_EXCEEDS_ORIGINAL");
            refundMethodFor(o.method());
            totalRemaining = totalRemaining.add(o.remaining());
        }
        if (approved.compareTo(totalRemaining) > 0)
            throw SalesReturnService.conflict("REFUND_EXCEEDS_ORIGINAL_PAYMENT");

        var amounts = new java.util.LinkedHashMap<Original, BigDecimal>();
        BigDecimal left = approved;
        // 1) Dieu chinh no truoc, theo thu tu phan thanh toan goc.
        for (var o : sorted) {
            if (left.signum() == 0) break;
            if (!"DEBT".equals(o.method())) continue;
            BigDecimal take = left.min(o.remaining());
            if (take.signum() > 0) { amounts.put(o, take); left = left.subtract(take); }
        }
        // 2) Phan da thu: ti le theo phan con lai, tran tung phan.
        if (left.signum() > 0) {
            var paid = sorted.stream().filter(o -> !"DEBT".equals(o.method())
                    && o.remaining().signum() > 0).toList();
            BigDecimal paidRemaining = paid.stream().map(Original::remaining)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            if (paid.isEmpty() || left.compareTo(paidRemaining) > 0)
                throw SalesReturnService.conflict("REFUND_EXCEEDS_ORIGINAL_PAYMENT");
            BigDecimal allocated = BigDecimal.ZERO;
            Original largest = null;
            for (var o : paid) {
                if (largest == null || o.remaining().compareTo(largest.remaining()) > 0) largest = o;
                BigDecimal share = left.multiply(o.remaining())
                        .divide(paidRemaining, 4, RoundingMode.HALF_UP)
                        .min(o.remaining());
                amounts.put(o, share);
                allocated = allocated.add(share);
            }
            BigDecimal residual = left.subtract(allocated);
            // Du lam tron (duong hoac am) vao phan con lai lon nhat, ton tran.
            if (residual.signum() != 0 && largest != null) {
                BigDecimal adjusted = amounts.get(largest).add(residual);
                if (adjusted.signum() < 0 || adjusted.compareTo(largest.remaining()) > 0) {
                    // Phan bo lai phan du theo thu tu con headroom.
                    amounts.put(largest, residual.signum() > 0 ? largest.remaining() : BigDecimal.ZERO);
                    BigDecimal rest = residual.subtract(amounts.get(largest)
                            .subtract(left.multiply(largest.remaining())
                                    .divide(paidRemaining, 4, RoundingMode.HALF_UP)
                                    .min(largest.remaining())));
                    for (var o : paid) {
                        if (rest.signum() == 0) break;
                        BigDecimal cur = amounts.get(o);
                        BigDecimal delta = rest.signum() > 0
                                ? rest.min(o.remaining().subtract(cur))
                                : rest.max(cur.negate());
                        amounts.put(o, cur.add(delta));
                        rest = rest.subtract(delta);
                    }
                    if (rest.signum() != 0)
                        throw SalesReturnService.conflict("REFUND_ALLOCATION_ROUNDING_FAILED");
                } else {
                    amounts.put(largest, adjusted);
                }
            }
        }
        var result = new ArrayList<Planned>();
        int seq = 1;
        for (var o : sorted) {
            BigDecimal amount = amounts.getOrDefault(o, BigDecimal.ZERO);
            if (amount.signum() <= 0) continue;
            result.add(new Planned(o.allocationId(), seq++, o.method(),
                    refundMethodFor(o.method()), amount.setScale(4, RoundingMode.HALF_UP)));
        }
        BigDecimal sum = result.stream().map(Planned::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (sum.compareTo(approved.setScale(4, RoundingMode.HALF_UP)) != 0)
            throw SalesReturnService.conflict("REFUND_ALLOCATION_ROUNDING_FAILED");
        return result;
    }
}
