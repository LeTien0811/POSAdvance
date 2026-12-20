package com.posadvance.platform.inventory.internal.stock.service;

import com.posadvance.platform.inventory.internal.inventory.enums.MovementType;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Tong hop + doi soat chot ngay kho (6A-7), ham thuan de test khong can DB.
 *
 * <p>DB aggregate theo (product, movementType) trong cua so ngay kinh doanh;
 * planner nay gom theo product: tong vao/ra, ban/tra, net. Doi soat ba
 * chieu trong module inventory: movement toan thoi gian vs ton tong
 * (balance) vs tong ton lo. Lech chi bao cao (discrepancy), khong tu sua
 * so, khong chan post: ban chot la chung cu doi soat.</p>
 *
 * <p>Ton lo chi doi soat khi co dong lot_balance (hang theo lo); hang
 * TRACKED khong co lo thi lotOnHand/discrepancy de null (khong ap dung),
 * khong bia 0. Balance thieu dong (chua tung co ton) coi nhu 0 de lech
 * movement khong co balance van lo ra.</p>
 */
public final class StockDailyClosePlanner {

    private StockDailyClosePlanner() {
    }

    /** Mot dong aggregate tu DB: product + loai movement trong cua so ngay. */
    public record TypeRow(String merchantProductId, MovementType movementType,
                          BigDecimal netDelta, BigDecimal inQty, BigDecimal outQty,
                          long movementCount) {
    }

    /** Ket qua doi soat mot product tai thoi diem chot. */
    public record ItemPlan(String merchantProductId, BigDecimal soldQty, BigDecimal returnedQty,
                           BigDecimal inQty, BigDecimal outQty, BigDecimal netDelta,
                           long movementCount, BigDecimal closingOnHandQty,
                           BigDecimal lotOnHandQty, BigDecimal balanceDiscrepancyQty,
                           BigDecimal lotDiscrepancyQty) {
        public boolean hasDiscrepancy() {
            return balanceDiscrepancyQty.signum() != 0
                    || (lotDiscrepancyQty != null && lotDiscrepancyQty.signum() != 0);
        }
    }

    public record ClosePlan(List<ItemPlan> items, BigDecimal totalSaleQuantity,
                            BigDecimal totalInQuantity, BigDecimal totalOutQuantity,
                            BigDecimal netQuantityDelta, long totalMovementCount,
                            int discrepancyProductCount) {
    }

    /**
     * @param rows            aggregate movement trong cua so ngay (DB-side)
     * @param balanceByProduct ton tong hien tai theo product (thieu = 0)
     * @param lotByProduct     tong ton lo theo product; chi chua product co lo
     * @param allTimeDeltaByProduct tong quantity_delta toan thoi gian theo product
     */
    public static ClosePlan plan(List<TypeRow> rows,
                                 Map<String, BigDecimal> balanceByProduct,
                                 Map<String, BigDecimal> lotByProduct,
                                 Map<String, BigDecimal> allTimeDeltaByProduct) {
        Map<String, Acc> byProduct = new LinkedHashMap<>();
        for (TypeRow row : rows) {
            Acc acc = byProduct.computeIfAbsent(row.merchantProductId(), id -> new Acc());
            acc.in = acc.in.add(nz(row.inQty()));
            acc.out = acc.out.add(nz(row.outQty()));
            acc.net = acc.net.add(nz(row.netDelta()));
            acc.count += row.movementCount();
            if (row.movementType() == MovementType.SALE) {
                acc.sold = acc.sold.add(nz(row.outQty()));
            } else if (row.movementType() == MovementType.SALE_RETURN) {
                acc.returned = acc.returned.add(nz(row.inQty()));
            }
        }
        List<ItemPlan> items = new ArrayList<>();
        BigDecimal totalSale = BigDecimal.ZERO;
        BigDecimal totalIn = BigDecimal.ZERO;
        BigDecimal totalOut = BigDecimal.ZERO;
        BigDecimal net = BigDecimal.ZERO;
        long totalCount = 0;
        int discrepancyProducts = 0;
        for (Map.Entry<String, Acc> entry : byProduct.entrySet()) {
            String productId = entry.getKey();
            Acc acc = entry.getValue();
            BigDecimal closing = nz(balanceByProduct.get(productId));
            BigDecimal lot = lotByProduct.get(productId);
            BigDecimal balanceDiscrepancy = closing.subtract(nz(allTimeDeltaByProduct.get(productId)));
            BigDecimal lotDiscrepancy = lot == null ? null : lot.subtract(closing);
            ItemPlan item = new ItemPlan(productId, acc.sold, acc.returned, acc.in, acc.out,
                    acc.net, acc.count, closing, lot, balanceDiscrepancy, lotDiscrepancy);
            items.add(item);
            totalSale = totalSale.add(acc.sold);
            totalIn = totalIn.add(acc.in);
            totalOut = totalOut.add(acc.out);
            net = net.add(acc.net);
            totalCount += acc.count;
            if (item.hasDiscrepancy()) {
                discrepancyProducts++;
            }
        }
        return new ClosePlan(List.copyOf(items), totalSale, totalIn, totalOut, net,
                totalCount, discrepancyProducts);
    }

    private static BigDecimal nz(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private static final class Acc {
        private BigDecimal sold = BigDecimal.ZERO;
        private BigDecimal returned = BigDecimal.ZERO;
        private BigDecimal in = BigDecimal.ZERO;
        private BigDecimal out = BigDecimal.ZERO;
        private BigDecimal net = BigDecimal.ZERO;
        private long count;
    }
}
