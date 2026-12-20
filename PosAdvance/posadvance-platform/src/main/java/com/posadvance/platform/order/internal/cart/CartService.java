package com.posadvance.platform.order.internal.cart;

import com.posadvance.platform.common.exception.BusinessException;

import com.posadvance.platform.order.api.cart.*;
import com.posadvance.platform.order.api.cart.CartContracts.*;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.order.internal.service.checkout.OrderCheckoutTransactionService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.*;
import org.springframework.http.HttpStatus;
import java.time.Instant;
import java.math.*;
import java.util.*;
import static com.posadvance.platform.order.internal.cart.CartAccess.*;

@Service
@RequiredArgsConstructor
@Transactional(rollbackFor = Exception.class)
class CartService implements CartApi {
    private final OrderCartRepository carts;
    private final OrderCartLineRepository lines;
    private final OrderCartPreparationRepository preparations;
    private final OrderCartEventRepository events;
    private final CartAccess access;
    private final CartCalculationService calculation;
    private final org.springframework.beans.factory.ObjectProvider<com.posadvance.platform.product.api.ProductConfigurationApi> configurationsProvider;

    /**
     * Lấy bean ProductConfigurationApi thật do module sở hữu cung cấp.
     * Thiếu bean (hoặc có nhiều bean) thì dừng ngay tại điểm dùng với
     * lỗi 503: không trả dữ liệu giả, không bỏ qua kiểm tra cấu hình.
     */
    private com.posadvance.platform.product.api.ProductConfigurationApi configurations() {
        com.posadvance.platform.product.api.ProductConfigurationApi provider = configurationsProvider == null ? null : configurationsProvider.getIfUnique();
        if (provider == null) {
            throw new BusinessException("PRODUCT_CONFIGURATION_PROVIDER_UNAVAILABLE", HttpStatus.SERVICE_UNAVAILABLE);
        }
        return provider;
    }

    private final ObjectProvider<CartCustomerAuthorityApi> customers;
    private final OrderCheckoutTransactionService checkout;
    private final ObjectMapper mapper;
    private final EntityManager em;

    public View create(Create command) {
        if (command == null || blank(command.storeId()) || badKey(command.requestKey()))
            throw error("CART_INVALID_CREATE", HttpStatus.BAD_REQUEST);
        return access.store(command.storeId(), (a, store) -> {
            var prior = carts.findByMerchantIdAndStoreIdAndMembershipDomainAndMembershipIdAndRequestKey(a.merchantId(),
                    store, a.membershipDomain().name(), a.membershipId(), command.requestKey());
            if (prior.isPresent()) {
                var c = prior.get();
                access.own(c, a);
                if (!Objects.equals(c.getInitialCustomerId(), command.customerId()))
                    throw error("CART_IDEMPOTENCY_CONFLICT", HttpStatus.CONFLICT);
                return access.locked(c.getId(), (locked, current) -> view(locked));
            }
            customer(a, store, command.customerId());
            var c = new OrderCart();
            c.setId(UUID.randomUUID());
            c.setMerchantId(a.merchantId());
            c.setStoreId(store);
            c.setMembershipId(a.membershipId());
            c.setMembershipDomain(a.membershipDomain().name());
            c.setCreatorId(a.keycloakUserId());
            c.setRequestKey(command.requestKey());
            c.setInitialCustomerId(command.customerId());
            c.setCustomerId(command.customerId());
            c.setStatus("ACTIVE");
            c.setVersion(1);
            c.setCreatedAt(Instant.now());
            c.setUpdatedAt(c.getCreatedAt());
            carts.saveAndFlush(c);
            audit(c, a, "CREATE");
            return view(c);
        });
    }

    public View get(UUID id) {
        return access.locked(id, (c, a) -> view(c));
    }

    @Transactional(readOnly = true)
    public Page<Summary> active(String store, int page, int size) {
        if (page < 0 || size < 1 || size > 100)
            throw error("CART_INVALID_PAGE", HttpStatus.BAD_REQUEST);
        var a = access.actor(store);
        return carts
                .active(a.merchantId(), store, a.membershipDomain().name(), a.membershipId(), a.keycloakUserId(),
                        Instant.now(), PageRequest.of(page, size))
                .map(c -> new Summary(c.getId(), c.getStoreId(), c.getStatus(), c.getVersion(), c.getCustomerId(),
                        c.getUpdatedAt()));
    }

    public View add(UUID id, Add command) {
        if (command == null || badKey(command.requestKey()) || blank(command.productId()))
            throw error("CART_INVALID_ITEM", HttpStatus.BAD_REQUEST);
        var qty = quantity(command.quantity());
        String requestedUnit = normalizeUnit(command.unitCode());
        return access.locked(id, (c, a) -> {
            open(c);
            var current = lockedLines(c);
            var prior = lines.findByCartIdAndRequestKey(id, command.requestKey());
            if (prior.isPresent()) {
                var l = prior.get();
                if (!l.getProductId().equals(command.productId())
                        || l.getInitialQuantity().compareTo(qty) != 0
                        || (requestedUnit != null && l.getUnitCode() != null
                                && !requestedUnit.equals(l.getUnitCode())))
                    throw error("CART_IDEMPOTENCY_CONFLICT", HttpStatus.CONFLICT);
                return view(c);
            }
            version(c, command.expectedVersion());
            // Tính thử một dòng để chuẩn hóa đơn vị (trống = cơ sở) và
            // chặn ngay sản phẩm không bán tại Điểm/chưa có giá/VAT.
            var probe = calculation.calculate(c.getMerchantId(), c.getStoreId(),
                    List.of(new CartCalculationService.Input(
                            UUID.randomUUID(), command.productId(), requestedUnit, qty)));
            String unit = probe.lines().values().iterator().next().unitCode();
            var active = current.stream().filter(l -> "ACTIVE".equals(l.getStatus())).toList();
            var existing = active.stream()
                    .filter(l -> l.getProductId().equals(command.productId())
                            && unit.equals(l.getUnitCode()))
                    .findFirst().orElse(null);
            if (existing == null && active.size() >= 100)
                throw error("CART_LINE_LIMIT", HttpStatus.BAD_REQUEST);

            // Tính lại cả giỏ với số lượng sau gộp để khuyến mãi theo
            // ngưỡng số lượng và tổng tiền đúng một nguồn Backend.
            List<CartCalculationService.Input> inputs = new ArrayList<>();
            for (var l : active) {
                BigDecimal lineQty = l == existing
                        ? quantity(l.getQuantity().add(qty)) : l.getQuantity();
                inputs.add(new CartCalculationService.Input(
                        l.getId(), l.getProductId(), l.getUnitCode(), lineQty));
            }
            UUID newLineId = existing == null ? UUID.randomUUID() : null;
            if (existing == null) {
                inputs.add(new CartCalculationService.Input(
                        newLineId, command.productId(), unit, qty));
            }
            var result = calculation.calculate(c.getMerchantId(), c.getStoreId(), inputs);

            invalidate(c);
            carts.flush();
            if (existing != null) {
                // Gộp cùng (productId, unitCode) thành một dòng; khóa
                // idempotency chuyển sang lần thêm gần nhất để retry
                // lần thêm này không cộng số lượng hai lần.
                existing.setQuantity(quantity(existing.getQuantity().add(qty)));
                existing.setInitialQuantity(qty);
                existing.setRequestKey(command.requestKey());
                existing.setQuantityRevision(Math.addExact(existing.getQuantityRevision(), 1));
                applySnapshot(existing, result.lines().get(existing.getId()));
            } else {
                var l = new OrderCartLine();
                l.setId(newLineId);
                l.setCartId(c.getId());
                l.setRequestKey(command.requestKey());
                l.setProductId(command.productId());
                l.setQuantity(qty);
                l.setInitialQuantity(qty);
                l.setStatus("ACTIVE");
                l.setQuantityRevision(1);
                l.setConfigurationId(configurations()
                        .pinCurrent(c.getMerchantId(), c.getStoreId(), l.getProductId()).id());
                applySnapshot(l, result.lines().get(newLineId));
                lines.saveAndFlush(l);
            }
            for (var l : active) {
                if (l != existing)
                    applySnapshot(l, result.lines().get(l.getId()));
            }
            lines.flush();
            changed(c, a, "ADD_ITEM");
            return view(c, result);
        });
    }

    public View quantity(UUID id, UUID lineId, Quantity command) {
        if (command == null)
            throw error("CART_INVALID_ITEM", HttpStatus.BAD_REQUEST);
        var qty = quantity(command.quantity());
        String requestedUnit = normalizeUnit(command.unitCode());
        return access.locked(id, (c, a) -> {
            open(c);
            version(c, command.expectedVersion());
            var all = lockedLines(c);
            var l = all.stream()
                    .filter(x -> x.getId().equals(lineId) && "ACTIVE".equals(x.getStatus()))
                    .findFirst()
                    .orElseThrow(() -> error("CART_LINE_UNAVAILABLE", HttpStatus.CONFLICT));
            String unit = requestedUnit != null ? requestedUnit : l.getUnitCode();
            if (l.getQuantity().compareTo(qty) == 0
                    && (unit == null || unit.equals(l.getUnitCode())))
                return view(c);
            if (unit != null && all.stream().anyMatch(x -> x != l
                    && "ACTIVE".equals(x.getStatus())
                    && x.getProductId().equals(l.getProductId())
                    && unit.equals(x.getUnitCode())))
                throw error("CART_LINE_UNIT_CONFLICT", HttpStatus.CONFLICT);
            // Đổi đơn vị: quantity là số theo đơn vị mới, không tự quy
            // đổi ngược; giá/khuyến mãi/VAT/tồn tính lại cả giỏ.
            var active = all.stream().filter(x -> "ACTIVE".equals(x.getStatus())).toList();
            List<CartCalculationService.Input> inputs = new ArrayList<>();
            for (var x : active) {
                inputs.add(x == l
                        ? new CartCalculationService.Input(x.getId(), x.getProductId(), unit, qty)
                        : new CartCalculationService.Input(
                                x.getId(), x.getProductId(), x.getUnitCode(), x.getQuantity()));
            }
            var result = calculation.calculate(c.getMerchantId(), c.getStoreId(), inputs);
            invalidate(c);
            l.setQuantity(qty);
            l.setQuantityRevision(Math.addExact(l.getQuantityRevision(), 1));
            for (var x : active)
                applySnapshot(x, result.lines().get(x.getId()));
            carts.flush();
            lines.flush();
            changed(c, a, "UPDATE_QUANTITY");
            return view(c, result);
        });
    }

    public View remove(UUID id, UUID lineId, long expected) {
        return access.locked(id, (c, a) -> {
            open(c);
            version(c, expected);
            var l = activeLine(c, lineId);
            invalidate(c);
            l.setStatus("REMOVED");
            lines.flush();
            changed(c, a, "REMOVE_ITEM");
            return view(c);
        });
    }

    public View customer(UUID id, Customer command) {
        if (command == null)
            throw error("CART_INVALID_CUSTOMER", HttpStatus.BAD_REQUEST);
        return access.locked(id, (c, a) -> {
            open(c);
            version(c, command.expectedVersion());
            customer(a, c.getStoreId(), command.customerId());
            if (Objects.equals(c.getCustomerId(), command.customerId()))
                return view(c);
            invalidate(c);
            c.setCustomerId(command.customerId());
            changed(c, a, "ATTACH_CUSTOMER");
            return view(c);
        });
    }

    public View cancel(UUID id, long expected) {
        return access.locked(id, (c, a) -> {
            if ("CANCELLED".equals(c.getStatus())
                    && (c.getVersion() == expected || Objects.equals(c.getTerminalFromVersion(), expected)))
                return view(c);
            open(c);
            version(c, expected);
            c.setTerminalFromVersion(expected);
            c.setStatus("CANCELLED");
            changed(c, a, "CANCEL");
            return view(c);
        });
    }

    public Preparation prepare(UUID id, long expected) {
        return access.locked(id, (c, a) -> {
            open(c);
            if ("PREPARED".equals(c.getStatus()) && (expected == c.getVersion() || expected == c.getVersion() - 1))
                return preparation(c);
            version(c, expected);
            var active = lockedLines(c).stream().filter(l -> "ACTIVE".equals(l.getStatus())).toList();
            if (active.isEmpty())
                throw error("CART_EMPTY", HttpStatus.CONFLICT);
            customer(a, c.getStoreId(), c.getCustomerId());
            for (var l : active.stream().sorted(Comparator.comparing(OrderCartLine::getProductId)).toList())
                configurations().requirePinned(c.getMerchantId(), c.getStoreId(), l.getProductId(),
                        l.getConfigurationId());
            // Evidence chốt theo calculation Backend tại thời điểm
            // prepare: đơn vị, giá, khuyến mãi, VAT, tồn cảnh báo.
            var result = calculation.calculate(c.getMerchantId(), c.getStoreId(), inputs(active));
            List<PreparedLine> evidence = new ArrayList<>();
            for (var l : active) {
                var line = result.lines().get(l.getId());
                applySnapshot(l, line);
                evidence.add(new PreparedLine(l.getId(), l.getProductId(), l.getQuantity(),
                        l.getSnapshotId(), l.getEvaluationId(), l.getQuantityRevision(),
                        json(line), l.getConfigurationId(), line.unitCode(), line));
            }
            lines.flush();
            c.setPreparationId(UUID.randomUUID());
            c.setStatus("PREPARED");
            changed(c, a, "PREPARE_CHECKOUT");
            var value = new Preparation(c.getPreparationId(), id, c.getVersion(),
                    result.totals().currencyCode(), result.totals().payableTotal(),
                    Instant.now(), evidence);
            var row = new OrderCartPreparation();
            row.setId(value.id());
            row.setCartId(id);
            row.setCartVersion(c.getVersion());
            row.setEvidenceJson(json(value));
            row.setCreatedAt(value.preparedAt());
            preparations.saveAndFlush(row);
            return value;
        });
    }

    public View consume(UUID id, Consume command) {
        if (command == null || command.preparationId() == null)
            throw error("CART_INVALID_CHECKOUT", HttpStatus.BAD_REQUEST);
        return access.locked(id, (c, a) -> {
            if ("CONSUMED".equals(c.getStatus())) {
                if (!command.preparationId().equals(c.getPreparationId())
                        || !(c.getVersion() == command.expectedVersion()
                                || Objects.equals(c.getTerminalFromVersion(), command.expectedVersion())))
                    throw error("CART_ALREADY_CONSUMED", HttpStatus.CONFLICT);
                return view(c);
            }
            open(c);
            version(c, command.expectedVersion());
            if (!"PREPARED".equals(c.getStatus()) || !command.preparationId().equals(c.getPreparationId()))
                throw error("CART_PREPARATION_CHANGED", HttpStatus.CONFLICT);
            var evidence = preparation(c);
            var active = lockedLines(c).stream().filter(l -> "ACTIVE".equals(l.getStatus())).toList();
            if (active.size() != evidence.lines().size())
                throw error("CART_PREPARATION_CHANGED", HttpStatus.CONFLICT);
            customer(a, c.getStoreId(), c.getCustomerId());
            for (var l : active.stream().sorted(Comparator.comparing(OrderCartLine::getProductId)).toList())
                configurations().requirePinned(c.getMerchantId(), c.getStoreId(), l.getProductId(),
                        l.getConfigurationId());
            // Tính lại và đối chiếu evidence: giá/khuyến mãi/VAT/đơn
            // vị đổi sau prepare thì chặn, không bán theo số cũ.
            var result = calculation.calculate(c.getMerchantId(), c.getStoreId(), inputs(active));
            if (result.totals().payableTotal().compareTo(evidence.total()) != 0)
                throw error("CART_PREPARATION_CHANGED", HttpStatus.CONFLICT);
            for (var l : active) {
                var line = result.lines().get(l.getId());
                boolean matches = evidence.lines().stream().anyMatch(p ->
                        p.lineId().equals(l.getId())
                                && p.productId().equals(l.getProductId())
                                && p.quantity().compareTo(l.getQuantity()) == 0
                                && p.quantityRevision() == l.getQuantityRevision()
                                && Objects.equals(p.configurationId(), l.getConfigurationId())
                                && p.calculation() != null
                                && line.unitCode().equals(p.unitCode())
                                && sameMoney(line.unitPrice(), p.calculation().unitPrice())
                                && sameMoney(line.lineDiscountTotal(),
                                        p.calculation().lineDiscountTotal())
                                && sameMoney(line.linePayable(), p.calculation().linePayable())
                                && Objects.equals(line.promotionId(),
                                        p.calculation().promotionId())
                                && Objects.equals(line.vatClassificationCode(),
                                        p.calculation().vatClassificationCode()));
                if (!matches)
                    throw error("CART_PREPARATION_CHANGED", HttpStatus.CONFLICT);
            }
            // Freeze giữ tồn/khuyến mãi + thanh toán kết hợp là 6A-4;
            // consume hiện tại vẫn qua lõi checkout chung và truyền
            // đúng sellingUnitCode của từng dòng.
            var order = checkout.prepareFrozenCashOrder(new PreparedCartCheckout(c, evidence));
            if (!a.keycloakUserId().equals(order.getCashierKeycloakUserId())
                    || !c.getMerchantId().equals(order.getMerchantId()) || !c.getStoreId().equals(order.getStoreId())
                    || order.getTotalAmount().compareTo(evidence.total()) != 0)
                throw error("CART_ORDER_RESULT_MISMATCH", HttpStatus.CONFLICT);
            c.setTerminalFromVersion(c.getVersion());
            c.setOrderId(order.getId());
            c.setStatus("CONSUMED");
            changed(c, a, "CONSUME");
            return view(c);
        });
    }

    private void customer(CurrentActorContext a, String store, String id) {
        if (id == null)
            return;
        if (blank(id))
            throw error("CART_INVALID_CUSTOMER", HttpStatus.BAD_REQUEST);
        var providers = customers.orderedStream().limit(2).toList();
        if (providers.size() != 1)
            throw error("CART_CUSTOMER_AUTHORITY_UNAVAILABLE", HttpStatus.SERVICE_UNAVAILABLE);
        providers.getFirst().requireCustomer(a.merchantId(), store, id);
    }

    private List<OrderCartLine> lockedLines(OrderCart c) {
        var result = lines.lockedLines(c.getId());
        for (var l : result)
            em.refresh(l, LockModeType.PESSIMISTIC_WRITE);
        return result;
    }

    private OrderCartLine activeLine(OrderCart c, UUID id) {
        return lockedLines(c).stream().filter(l -> l.getId().equals(id) && "ACTIVE".equals(l.getStatus())).findFirst()
                .orElseThrow(() -> error("CART_LINE_UNAVAILABLE", HttpStatus.CONFLICT));
    }

    private static BigDecimal quantity(BigDecimal q) {
        if (q == null || q.signum() <= 0 || q.stripTrailingZeros().scale() > 4 || (long) q.precision() - q.scale() > 15)
            throw error("CART_INVALID_QUANTITY", HttpStatus.BAD_REQUEST);
        return q.setScale(4, RoundingMode.UNNECESSARY);
    }

    private static boolean badKey(String key) {
        return key == null || key.isBlank() || key.length() > 120;
    }

    private void invalidate(OrderCart c) {
        c.setStatus("ACTIVE");
        c.setPreparationId(null);
        carts.saveAndFlush(c);
    }

    private void changed(OrderCart c, CurrentActorContext a, String action) {
        c.setVersion(Math.addExact(c.getVersion(), 1));
        c.setUpdatedAt(Instant.now());
        carts.saveAndFlush(c);
        audit(c, a, action);
    }

    private void audit(OrderCart c, CurrentActorContext a, String action) {
        var e = new OrderCartEvent();
        e.setId(UUID.randomUUID());
        e.setCartId(c.getId());
        e.setCartVersion(c.getVersion());
        e.setAction(action);
        e.setActorId(a.keycloakUserId());
        e.setMembershipId(a.membershipId());
        e.setMembershipDomain(a.membershipDomain().name());
        e.setOccurredAt(Instant.now());
        events.saveAndFlush(e);
    }

    private static String normalizeUnit(String unitCode) {
        return unitCode == null || unitCode.isBlank()
                ? null : unitCode.trim().toUpperCase(Locale.ROOT);
    }

    private static List<CartCalculationService.Input> inputs(List<OrderCartLine> active) {
        return active.stream()
                .map(l -> new CartCalculationService.Input(
                        l.getId(), l.getProductId(), l.getUnitCode(), l.getQuantity()))
                .toList();
    }

    /** Ghi snapshot đơn vị V5_149 từ calculation Backend. */
    private static void applySnapshot(OrderCartLine l, LineCalculation line) {
        if (line == null)
            throw error("CART_CALCULATION_UNAVAILABLE", HttpStatus.CONFLICT);
        l.setUnitCode(line.unitCode());
        l.setConversionRate(line.conversionRate());
        l.setBaseUnitCode(line.baseUnitCode());
        l.setBaseQuantity(line.baseQuantity());
    }

    private static boolean sameMoney(BigDecimal left, BigDecimal right) {
        return left == null ? right == null
                : right != null && left.compareTo(right) == 0;
    }

    private Preparation preparation(OrderCart c) {
        try {
            var row = preparations.findById(c.getPreparationId())
                    .filter(p -> c.getId().equals(p.getCartId()) && c.getVersion() == p.getCartVersion())
                    .orElseThrow(() -> error("CART_PREPARATION_CHANGED", HttpStatus.CONFLICT));
            return mapper.readValue(row.getEvidenceJson(), Preparation.class);
        } catch (java.io.IOException ex) {
            throw error("CART_PREPARATION_CORRUPT", HttpStatus.CONFLICT);
        }
    }

    private String json(Object value) {
        try {
            return mapper.writeValueAsString(value);
        } catch (java.io.IOException ex) {
            throw error("CART_EVIDENCE_SERIALIZATION_FAILED", HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }

    private View view(OrderCart c) {
        return view(c, null);
    }

    private View view(OrderCart c, CartCalculationService.Result calculated) {
        var all = lockedLines(c);
        var active = all.stream().filter(l -> "ACTIVE".equals(l.getStatus())).toList();
        boolean readable = Set.of("ACTIVE", "PREPARED").contains(c.getStatus())
                && (c.getExpiresAt() == null || c.getExpiresAt().isAfter(Instant.now()));
        Map<UUID, LineCalculation> calculations = Map.of();
        Totals totals = null;
        if (readable && !active.isEmpty()) {
            if (calculated != null) {
                calculations = calculated.lines();
                totals = calculated.totals();
            } else if ("PREPARED".equals(c.getStatus())) {
                // Giỏ đã chốt hiện evidence đã lưu, không tính lại live
                // làm lệch preparation.
                try {
                    var evidence = preparation(c);
                    Map<UUID, LineCalculation> byLine = new HashMap<>();
                    for (var p : evidence.lines())
                        if (p.calculation() != null)
                            byLine.put(p.lineId(), p.calculation());
                    calculations = byLine;
                    totals = totalsOf(byLine.values(), evidence.currencyCode());
                } catch (BusinessException ignored) {
                    calculations = Map.of();
                }
            } else {
                try {
                    var result = calculation.calculate(
                            c.getMerchantId(), c.getStoreId(), inputs(active));
                    calculations = result.lines();
                    totals = result.totals();
                } catch (BusinessException ex) {
                    // Đọc giỏ không khóa đường xóa dòng/hủy giỏ khi giá
                    // hoặc cấu hình vừa đổi; add/prepare vẫn chặn cứng
                    // với mã lỗi rõ ràng, view chỉ thiếu calculation.
                    calculations = Map.of();
                    totals = null;
                }
            }
        }
        List<Line> result = new ArrayList<>();
        for (var l : all) {
            result.add(new Line(l.getId(), l.getProductId(), l.getQuantity(), l.getStatus(),
                    l.getVersion() == null ? 0 : l.getVersion(), l.getQuantityRevision(),
                    l.getSnapshotId(), l.getEvaluationId(), null, l.getConfigurationId(),
                    l.getUnitCode(), l.getConversionRate(), l.getBaseUnitCode(),
                    l.getBaseQuantity(), calculations.get(l.getId())));
        }
        return new View(c.getId(), c.getMerchantId(), c.getStoreId(), c.getMembershipId(),
                c.getMembershipDomain(), c.getCreatorId(), c.getCustomerId(), c.getStatus(),
                c.getVersion(), c.getCreatedAt(), c.getUpdatedAt(), c.getExpiresAt(),
                c.getPreparationId(), c.getOrderId(), result, totals);
    }

    private static Totals totalsOf(Collection<LineCalculation> lines, String currency) {
        if (lines.isEmpty())
            return null;
        BigDecimal subtotal = BigDecimal.ZERO, discount = BigDecimal.ZERO,
                net = BigDecimal.ZERO, taxable = BigDecimal.ZERO,
                vat = BigDecimal.ZERO, payable = BigDecimal.ZERO;
        for (var line : lines) {
            subtotal = subtotal.add(line.lineSubtotal());
            discount = discount.add(line.lineDiscountTotal());
            net = net.add(line.lineNetTotal());
            taxable = taxable.add(line.taxableBase() == null
                    ? BigDecimal.ZERO : line.taxableBase());
            vat = vat.add(line.vatAmount() == null ? BigDecimal.ZERO : line.vatAmount());
            payable = payable.add(line.linePayable() == null
                    ? BigDecimal.ZERO : line.linePayable());
        }
        return new Totals(subtotal, discount, net, taxable, vat, payable,
                currency == null ? "VND" : currency);
    }
}
