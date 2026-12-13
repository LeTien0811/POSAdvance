package com.posadvance.platform.inventory.internal.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Quy tắc định giá tồn kho DEC-09, tách khỏi thứ tự lấy hàng vật lý FEFO/FIFO.
 * Mọi số lượng/giá đều dùng BigDecimal; thiếu lớp giá hoặc tồn âm V1 bị từ chối,
 * không thay bằng 0 và không kẹp (clamp) kết quả.
 */
public final class InventoryValuation {

    public enum Method {
        SPECIFIC_IDENTIFICATION,
        FIFO,
        MOVING_WEIGHTED_AVERAGE,
        PERIODIC_WEIGHTED_AVERAGE;

        /** Chuẩn hóa mã chính sách đã lưu; mã lạ bị từ chối thay vì mặc định WAC. */
        public static Method parse(String value) {
            if (value == null || value.isBlank()) {
                throw new IllegalArgumentException("VALUATION_METHOD_REQUIRED");
            }
            return switch (value.trim().toUpperCase()) {
                case "SPECIFIC_IDENTIFICATION", "SPECIFIC_ID", "SPECIFIC" -> SPECIFIC_IDENTIFICATION;
                case "FIFO" -> FIFO;
                case "MOVING_WEIGHTED_AVERAGE", "MOVING_WAC", "WAC", "WAC_AT_PHYSICAL_COMMIT" ->
                        MOVING_WEIGHTED_AVERAGE;
                case "PERIODIC_WEIGHTED_AVERAGE", "PERIODIC_WAC" -> PERIODIC_WEIGHTED_AVERAGE;
                default -> throw new IllegalArgumentException("VALUATION_METHOD_UNSUPPORTED:" + value);
            };
        }
    }

    /** Lớp chi phí bất biến; lotId bắt buộc khi định danh cụ thể. */
    public record CostLayer(String lotId, BigDecimal quantity, BigDecimal unitCost, Instant receivedAt) {
        public CostLayer {
            requirePositive(quantity, "COST_LAYER_QUANTITY_INVALID");
            requireNonNegative(unitCost, "COST_LAYER_UNIT_COST_INVALID");
        }
    }

    /** Phần chi phí lấy từ một lớp, dùng làm bằng chứng giá vốn. */
    public record CostAllocation(String lotId, BigDecimal quantity, BigDecimal unitCost, BigDecimal lineCogs) {
    }

    public record IssueCost(Method method, BigDecimal quantity, BigDecimal unitCost,
                            BigDecimal lineCogs, List<CostAllocation> allocations, boolean provisional) {
        public IssueCost {
            allocations = List.copyOf(allocations);
        }
    }

    private InventoryValuation() {
    }

    // --- Hàm phụ trợ ---

    private static void requirePositive(BigDecimal value, String code) {
        if (value == null || value.signum() <= 0) throw new IllegalArgumentException(code);
    }

    private static void requireNonNegative(BigDecimal value, String code) {
        if (value == null || value.signum() < 0) throw new IllegalArgumentException(code);
    }

    private static BigDecimal money(BigDecimal value) {
        return value.setScale(4, RoundingMode.HALF_UP);
    }

    private static BigDecimal totalQuantity(List<CostLayer> layers) {
        return layers.stream().map(CostLayer::quantity).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static BigDecimal totalValue(List<CostLayer> layers) {
        return layers.stream()
                .map(layer -> layer.quantity().multiply(layer.unitCost()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static IssueCost fromAllocations(Method method, BigDecimal quantity,
                                             List<CostAllocation> allocations, boolean provisional) {
        BigDecimal cogs = allocations.stream().map(CostAllocation::lineCogs)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal unit = quantity.signum() == 0 ? BigDecimal.ZERO
                : cogs.divide(quantity, 4, RoundingMode.HALF_UP);
        return new IssueCost(method, quantity, money(unit), money(cogs), allocations, provisional);
    }

    private static IssueCost consumeInOrder(Method method, List<CostLayer> ordered, BigDecimal quantity) {
        if (totalQuantity(ordered).compareTo(quantity) < 0) {
            throw new IllegalArgumentException("INSUFFICIENT_COST_LAYERS_NO_NEGATIVE_STOCK");
        }
        List<CostAllocation> allocations = new ArrayList<>();
        BigDecimal remaining = quantity;
        for (CostLayer layer : ordered) {
            if (remaining.signum() == 0) break;
            BigDecimal take = remaining.min(layer.quantity());
            allocations.add(new CostAllocation(layer.lotId(), take, money(layer.unitCost()),
                    money(take.multiply(layer.unitCost()))));
            remaining = remaining.subtract(take);
        }
        return fromAllocations(method, quantity, allocations, false);
    }

    // --- Nghiệp vụ chính ---

    /**
     * Tính giá vốn xuất kho theo đúng một trong bốn phương pháp DEC-09.
     * FIFO costing xếp lớp theo thời điểm nhập; FEFO chỉ quyết định lô vật lý
     * ở tầng picking và không được truyền vào đây để đổi thứ tự costing.
     */
    public static IssueCost issue(Method method, List<CostLayer> layers, BigDecimal quantity,
                                  String specificLotId) {
        Objects.requireNonNull(method, "method");
        requirePositive(quantity, "ISSUE_QUANTITY_INVALID");
        if (layers == null || layers.isEmpty()) {
            throw new IllegalArgumentException("COST_LAYERS_REQUIRED");
        }
        return switch (method) {
            case SPECIFIC_IDENTIFICATION -> {
                if (specificLotId == null || specificLotId.isBlank()) {
                    throw new IllegalArgumentException("SPECIFIC_LOT_REQUIRED");
                }
                yield consumeInOrder(method,
                        layers.stream().filter(layer -> specificLotId.equals(layer.lotId())).toList(), quantity);
            }
            case FIFO -> consumeInOrder(method, layers.stream()
                    .sorted(Comparator.comparing(CostLayer::receivedAt,
                            Comparator.nullsLast(Comparator.naturalOrder())))
                    .toList(), quantity);
            case MOVING_WEIGHTED_AVERAGE -> {
                if (totalQuantity(layers).compareTo(quantity) < 0) {
                    throw new IllegalArgumentException("INSUFFICIENT_STOCK_NO_NEGATIVE_STOCK");
                }
                BigDecimal unit = totalValue(layers).divide(totalQuantity(layers), 4, RoundingMode.HALF_UP);
                yield fromAllocations(method, quantity,
                        List.of(new CostAllocation(null, quantity, unit, money(quantity.multiply(unit)))), false);
            }
            case PERIODIC_WEIGHTED_AVERAGE -> {
                if (totalQuantity(layers).compareTo(quantity) < 0) {
                    throw new IllegalArgumentException("INSUFFICIENT_STOCK_NO_NEGATIVE_STOCK");
                }
                BigDecimal unit = totalValue(layers).divide(totalQuantity(layers), 4, RoundingMode.HALF_UP);
                // Giá kỳ chỉ chốt cuối kỳ; trong kỳ là provisional và phải điều chỉnh bằng correctionDelta.
                yield fromAllocations(method, quantity,
                        List.of(new CostAllocation(null, quantity, unit, money(quantity.multiply(unit)))), true);
            }
        };
    }

    /** Bình quân gia quyền di động sau nhập; tồn trước nhập không được âm. */
    public static BigDecimal movingAverageAfterReceipt(BigDecimal onHand, BigDecimal averageUnitCost,
                                                       BigDecimal receiptQuantity, BigDecimal receiptUnitCost) {
        requireNonNegative(onHand, "ON_HAND_NEGATIVE_NOT_ALLOWED_V1");
        requireNonNegative(averageUnitCost, "AVERAGE_UNIT_COST_INVALID");
        requirePositive(receiptQuantity, "RECEIPT_QUANTITY_INVALID");
        requireNonNegative(receiptUnitCost, "RECEIPT_UNIT_COST_INVALID");
        BigDecimal value = onHand.multiply(averageUnitCost)
                .add(receiptQuantity.multiply(receiptUnitCost));
        return value.divide(onHand.add(receiptQuantity), 4, RoundingMode.HALF_UP);
    }

    /** Chênh lệch điều chỉnh khi giá provisional được chốt final; giữ dấu, không clamp. */
    public static BigDecimal correctionDelta(IssueCost provisional, IssueCost finalCost) {
        Objects.requireNonNull(provisional, "provisional");
        Objects.requireNonNull(finalCost, "finalCost");
        if (provisional.quantity().compareTo(finalCost.quantity()) != 0) {
            throw new IllegalArgumentException("CORRECTION_QUANTITY_MISMATCH");
        }
        return money(finalCost.lineCogs().subtract(provisional.lineCogs()));
    }
}
