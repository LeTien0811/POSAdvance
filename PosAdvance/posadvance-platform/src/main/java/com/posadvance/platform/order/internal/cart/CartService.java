package com.posadvance.platform.order.internal.cart;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.inventory.api.InventoryHoldApi;
import com.posadvance.platform.price.api.PromotionClaimApi;
import com.posadvance.platform.product.api.VatClassificationApi;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;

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

    // Freeze 6A-4a: setter injection de khong vo fixture dung tay cu.
    private com.posadvance.platform.inventory.api.InventoryHoldApi holds;
    private ObjectProvider<com.posadvance.platform.price.api.PromotionClaimApi> claimsProvider;
    private com.posadvance.platform.product.api.VatClassificationApi vatClassifications;
    @org.springframework.beans.factory.annotation.Value("${order.cart.frozen-ttl-minutes:15}")
    private long frozenTtlMinutes = 15;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void freezeContracts(com.posadvance.platform.inventory.api.InventoryHoldApi holds,
            ObjectProvider<com.posadvance.platform.price.api.PromotionClaimApi> claims,
            com.posadvance.platform.product.api.VatClassificationApi vatClassifications) {
        this.holds = holds;
        this.claimsProvider = claims;
        this.vatClassifications = vatClassifications;
    }

    // 6B-1A-FIX2: setter injection de khong vo fixture dung tay cu;
    // production Spring nap bean ProductCatalogQueryApi that.
    private com.posadvance.platform.product.api.ProductCatalogQueryApi catalog;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void catalogContracts(
            com.posadvance.platform.product.api.ProductCatalogQueryApi catalog) {
        this.catalog = catalog;
    }

    /**
     * Don vi ACTIVE theo lo cho toan bo san pham trong gio, mot lenh
     * goi duy nhat (khong N+1), de FE dung dropdown doi don vi sau
     * F5 ke ca khi san pham khong nam tren trang catalog. Thieu bean
     * (fixture cu) hoac loi doc catalog thi tra rong: doc gio khong
     * khoa duong xoa dong/huy gio.
     */
    private Map<String, List<AvailableUnit>> availableUnitsByProduct(
            String merchantId, List<OrderCartLine> cartLines) {
        if (catalog == null || cartLines.isEmpty()) {
            return Map.of();
        }
        List<String> productIds = cartLines.stream()
                .map(OrderCartLine::getProductId).distinct().toList();
        try {
            Map<String, List<AvailableUnit>> result = new HashMap<>();
            catalog.findActiveUnitsByProductIds(merchantId, productIds)
                    .forEach((productId, units) -> result.put(productId,
                            units.stream().map(u -> new AvailableUnit(
                                    u.uomCode(),
                                    u.displayName() == null || u.displayName().isBlank()
                                            ? u.uomCode() : u.displayName(),
                                    u.conversionFactor())).toList()));
            return result;
        } catch (BusinessException ex) {
            return Map.of();
        }
    }

    private com.posadvance.platform.price.api.PromotionClaimApi claims() {
        var provider = claimsProvider == null ? null : claimsProvider.getIfUnique();
        if (provider == null)
            throw error("PROMOTION_CLAIM_PROVIDER_UNAVAILABLE", HttpStatus.SERVICE_UNAVAILABLE);
        return provider;
    }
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
        return access.locked(id, (c, a) -> {
            expireIfDue(c, a);
            return view(c);
        });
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
                        c.getUpdatedAt(), c.getFrozenExpiresAt(),
                        CartContracts.calculateRemainingSeconds(c.getFrozenExpiresAt(), Instant.now())));
    }

    /**
     * Gio hien hanh duy nhat cua thu ngan tai Diem (6B-1-BE) de FE
     * phuc hoi khi mo POS/F5/doi Diem: FROZEN con han truoc ACTIVE
     * truoc PREPARED. Doc qua get() de khoa dong, fence WorkingContext
     * va don gio FROZEN vua het han giua luc chon va luc doc; khong co
     * gio dang mo thi cart=null. Doi Diem chi doc gio cua Diem moi,
     * tuyet doi khong Unfreeze ngam gio Diem cu.
     */
    public CurrentCart current(String store) {
        if (blank(store))
            throw error("CART_INVALID_STORE", HttpStatus.BAD_REQUEST);
        var a = access.actor(store);
        var candidates = carts.currentCandidates(a.merchantId(), store,
                a.membershipDomain().name(), a.membershipId(), a.keycloakUserId(),
                Instant.now(), PageRequest.of(0, 1));
        if (candidates.isEmpty())
            return new CurrentCart(null);
        return new CurrentCart(get(candidates.get(0).getId()));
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
            if ("FROZEN".equals(c.getStatus())) {
                version(c, expected);
                releaseFrozen(c, "FROZEN_CANCEL");
                clearFrozen(c);
                c.setTerminalFromVersion(expected);
                c.setStatus("CANCELLED");
                changed(c, a, "CANCEL");
                return view(c);
            }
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


    /**
     * Freeze 6A-4a: chot evidence gia/khuyen mai/VAT, claim ngan sach
     * khuyen mai theo frozenOrderId va giu ton theo lo trong TTL 15
     * phut. Thu tu khoa toan cuc: Product/UOM FOR SHARE (calculation)
     * -> VAT FOR SHARE -> Promotion claim tang dan promotionId ->
     * Inventory balance/lot tang dan (hold service). Checkout
     * confirm/fulfill + thanh toan ket hop la 6A-4b; consume cu khong
     * duoc dung tren gio FROZEN de khong tru ton/claim hai lan.
     */
    public Frozen freeze(UUID id, long expected) {
        return access.locked(id, (c, a) -> {
            if ("FROZEN".equals(c.getStatus())) {
                if (expireIfDue(c, a))
                    throw error("CART_FROZEN_EXPIRED", HttpStatus.CONFLICT);
                if (expected == c.getVersion() || expected == c.getVersion() - 1)
                    return new Frozen(preparation(c), c.getFrozenExpiresAt(),
                            c.getReservationId(), c.getFrozenOrderId(),
                            CartContracts.calculateRemainingSeconds(c.getFrozenExpiresAt(), Instant.now()));
                version(c, expected);
            }
            open(c);
            version(c, expected);
            var active = lockedLines(c).stream().filter(l -> "ACTIVE".equals(l.getStatus())).toList();
            if (active.isEmpty())
                throw error("CART_EMPTY", HttpStatus.CONFLICT);
            customer(a, c.getStoreId(), c.getCustomerId());
            for (var l : active.stream().sorted(Comparator.comparing(OrderCartLine::getProductId)).toList())
                configurations().requirePinned(c.getMerchantId(), c.getStoreId(), l.getProductId(),
                        l.getConfigurationId());
            var result = calculation.calculate(c.getMerchantId(), c.getStoreId(), inputs(active));
            for (var l : active) {
                var line = result.lines().get(l.getId());
                if (line == null || !line.sufficientStock())
                    throw error("INSUFFICIENT_STOCK", HttpStatus.CONFLICT);
            }
            lockVat(result);
            UUID frozenOrderId = UUID.randomUUID();
            UUID preparationId = UUID.randomUUID();
            Instant expiresAt = Instant.now().plus(java.time.Duration.ofMinutes(
                    Math.max(1, frozenTtlMinutes)));
            boolean anyTracked = active.stream().anyMatch(l ->
                    Boolean.TRUE.equals(result.lines().get(l.getId()).trackInventory()));
            UUID reservationId = anyTracked ? preparationId : null;
            List<String> claimIds = claimPromotions(c, result, frozenOrderId);
            List<PreparedLine> evidence = new ArrayList<>();
            for (var l : active) {
                var line = result.lines().get(l.getId());
                applySnapshot(l, line);
                evidence.add(new PreparedLine(l.getId(), l.getProductId(), l.getQuantity(),
                        l.getSnapshotId(), l.getEvaluationId(), l.getQuantityRevision(),
                        json(line), l.getConfigurationId(), line.unitCode(), line));
            }
            lines.flush();
            c.setPreparationId(preparationId);
            c.setStatus("FROZEN");
            c.setFrozenOrderId(frozenOrderId);
            c.setFrozenExpiresAt(expiresAt);
            c.setReservationId(reservationId);
            changed(c, a, "FREEZE");
            var value = new Preparation(preparationId, id, c.getVersion(),
                    result.totals().currencyCode(), result.totals().payableTotal(),
                    Instant.now(), evidence, expiresAt, reservationId, frozenOrderId, claimIds);
            var row = new OrderCartPreparation();
            row.setId(value.id());
            row.setCartId(id);
            row.setCartVersion(c.getVersion());
            row.setEvidenceJson(json(value));
            row.setCreatedAt(value.preparedAt());
            preparations.saveAndFlush(row);
            if (reservationId != null) {
                if (holds == null)
                    throw error("RESERVATION_PROVIDER_UNAVAILABLE", HttpStatus.SERVICE_UNAVAILABLE);
                var holdLines = active.stream()
                        .filter(l -> Boolean.TRUE.equals(result.lines().get(l.getId()).trackInventory()))
                        .sorted(Comparator.comparing(OrderCartLine::getProductId)
                                .thenComparing(OrderCartLine::getId))
                        .map(l -> {
                            var line = result.lines().get(l.getId());
                            return new com.posadvance.platform.inventory.api.InventoryHoldApi.Line(
                                    l.getId(), l.getProductId(), line.baseQuantity(), l.getConfigurationId(),
                                    line.unitCode(), l.getQuantity(), line.conversionRate(), line.baseUnitCode());
                        }).toList();
                com.posadvance.platform.inventory.api.InventoryHoldApi.State held;
                try {
                    held = holds.hold(new com.posadvance.platform.inventory.api.InventoryHoldApi.Hold(
                            c.getMerchantId(), c.getStoreId(), "CART", c.getId(), c.getVersion(),
                            "CART_FREEZE:" + preparationId, holdLines, expiresAt, reservationId));
                } catch (BusinessException ex) {
                    if ("RESERVATION_INSUFFICIENT_AVAILABLE".equals(ex.getErrorCode())
                            || "RESERVATION_INSUFFICIENT_LOTS".equals(ex.getErrorCode()))
                        throw error("INSUFFICIENT_STOCK", HttpStatus.CONFLICT);
                    throw ex;
                }
                if (!reservationId.equals(held.id()) || !"HELD".equals(held.status()))
                    throw error("RESERVATION_STATE_CHANGED", HttpStatus.CONFLICT);
            }
            return new Frozen(value, expiresAt, reservationId, frozenOrderId,
                    CartContracts.calculateRemainingSeconds(expiresAt, Instant.now()));
        });
    }

    /** Unfreeze: nha hold + claim dung mot lan, gio ve ACTIVE. */
    public View unfreeze(UUID id, long expected) {
        return access.locked(id, (c, a) -> {
            if ("ACTIVE".equals(c.getStatus())
                    && (expected == c.getVersion() || expected == c.getVersion() - 1))
                return view(c);
            if (!"FROZEN".equals(c.getStatus()))
                throw error("CART_NOT_FROZEN", HttpStatus.CONFLICT);
            version(c, expected);
            boolean expired = c.getFrozenExpiresAt() != null
                    && !c.getFrozenExpiresAt().isAfter(Instant.now());
            releaseFrozen(c, expired ? "FROZEN_EXPIRED" : "FROZEN_UNFREEZE");
            clearFrozen(c);
            c.setStatus("ACTIVE");
            changed(c, a, expired ? "EXPIRE_FREEZE" : "UNFREEZE");
            return view(c);
        });
    }

    /** Job he thong don gio frozen het han; moi gio mot transaction. */
    public boolean expireDueFrozen(UUID id) {
        var observed = carts.findById(id).orElse(null);
        if (observed == null || !"FROZEN".equals(observed.getStatus())
                || observed.getFrozenExpiresAt() == null
                || observed.getFrozenExpiresAt().isAfter(Instant.now()))
            return false;
        var c = carts.lock(id).orElse(null);
        if (c == null)
            return false;
        em.refresh(c, LockModeType.PESSIMISTIC_WRITE);
        if (!"FROZEN".equals(c.getStatus()) || c.getFrozenExpiresAt() == null
                || c.getFrozenExpiresAt().isAfter(Instant.now()))
            return false;
        releaseFrozenSystem(c);
        clearFrozen(c);
        c.setStatus("ACTIVE");
        c.setVersion(Math.addExact(c.getVersion(), 1));
        c.setUpdatedAt(Instant.now());
        carts.saveAndFlush(c);
        auditSystem(c, "EXPIRE_FREEZE");
        return true;
    }

    private boolean expireIfDue(OrderCart c, CurrentActorContext a) {
        if (!"FROZEN".equals(c.getStatus()) || c.getFrozenExpiresAt() == null
                || c.getFrozenExpiresAt().isAfter(Instant.now()))
            return false;
        releaseFrozen(c, "FROZEN_EXPIRED");
        clearFrozen(c);
        c.setStatus("ACTIVE");
        changed(c, a, "EXPIRE_FREEZE");
        return true;
    }

    private void releaseFrozen(OrderCart c, String reason) {
        if (c.getReservationId() != null) {
            if (holds == null)
                throw error("RESERVATION_PROVIDER_UNAVAILABLE", HttpStatus.SERVICE_UNAVAILABLE);
            var state = holds.release(new com.posadvance.platform.inventory.api.InventoryHoldApi.Transition(
                    c.getReservationId(), 1, "CART_RELEASE:" + c.getPreparationId(), null));
            if (!"RELEASED".equals(state.status()) && !"EXPIRED".equals(state.status()))
                throw error("RESERVATION_STATE_CHANGED", HttpStatus.CONFLICT);
        }
        releaseClaims(c, reason);
    }

    private void releaseFrozenSystem(OrderCart c) {
        if (c.getReservationId() != null && holds != null)
            holds.expireDue(c.getReservationId(), Instant.now());
        releaseClaims(c, "FROZEN_EXPIRED");
    }

    private void releaseClaims(OrderCart c, String reason) {
        if (c.getFrozenOrderId() == null)
            return;
        // Khong co claim (don khong khuyen mai) la no-op trong Price.
        claims().releaseForSource(c.getMerchantId(), "ORDER", c.getFrozenOrderId().toString(),
                reason + ":" + c.getId());
    }

    private static void clearFrozen(OrderCart c) {
        c.setPreparationId(null);
        c.setReservationId(null);
        c.setFrozenOrderId(null);
        c.setFrozenExpiresAt(null);
    }

    private List<String> claimPromotions(OrderCart c, CartCalculationService.Result result, UUID frozenOrderId) {
        Map<String, BigDecimal> byPromotion = new TreeMap<>();
        for (var line : result.lines().values()) {
            if (line.promotionId() != null && line.lineDiscountTotal() != null
                    && line.lineDiscountTotal().signum() > 0)
                byPromotion.merge(line.promotionId(), line.lineDiscountTotal(), BigDecimal::add);
        }
        List<String> claimIds = new ArrayList<>();
        for (var entry : byPromotion.entrySet()) {
            var claim = claims().claim(c.getMerchantId(), entry.getKey(), "ORDER",
                    frozenOrderId.toString(), entry.getValue());
            claimIds.add(claim.claimId());
        }
        return claimIds;
    }

    private void lockVat(CartCalculationService.Result result) {
        if (vatClassifications == null)
            throw error("VAT_CLASSIFICATION_PROVIDER_UNAVAILABLE", HttpStatus.SERVICE_UNAVAILABLE);
        Map<String, LineCalculation> byCode = new TreeMap<>();
        for (var line : result.lines().values())
            byCode.putIfAbsent(line.vatClassificationCode(), line);
        for (var entry : byCode.entrySet()) {
            var vat = vatClassifications.lockAndValidateActiveVat(entry.getKey());
            var line = entry.getValue();
            if (vat == null || !Objects.equals(vat.taxTreatment(), line.vatTaxTreatment())
                    || (vat.ratePercent() == null) != (line.vatRatePercent() == null)
                    || (vat.ratePercent() != null && vat.ratePercent().compareTo(line.vatRatePercent()) != 0))
                throw error("CART_PREPARATION_CHANGED", HttpStatus.CONFLICT);
        }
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
            if ("FROZEN".equals(c.getStatus())) {
                if (expireIfDue(c, a))
                    throw error("CART_FROZEN_EXPIRED", HttpStatus.CONFLICT);
                // Checkout confirm/fulfill tren hold/claim la 6A-4b.
                throw error("CART_FROZEN_CHECKOUT_REQUIRED", HttpStatus.CONFLICT);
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

    /**
     * 6A-4b checkout confirm/fulfill: chi tren gio FROZEN con han, dung
     * evidence da chot o Freeze (khong tinh lai gia/khuyen mai/VAT),
     * commit hold + claim da giu, thanh toan ket hop toi da 2 phuong
     * thuc CASH/MANUAL_TRANSFER/DEBT tong bang tong evidence. Ban no
     * bat buoc khach. Retry tren gio CONSUMED cung preparation tra
     * cung don, khong tru ton/ghi no hai lan.
     */
    public CheckoutResult checkout(UUID id, Checkout command) {
        if (command == null || command.preparationId() == null)
            throw error("CART_INVALID_CHECKOUT", HttpStatus.BAD_REQUEST);
        return access.locked(id, (c, a) -> {
            if ("CONSUMED".equals(c.getStatus())) {
                if (!command.preparationId().equals(c.getPreparationId())
                        || !(c.getVersion() == command.expectedVersion()
                                || Objects.equals(c.getTerminalFromVersion(), command.expectedVersion())))
                    throw error("CART_ALREADY_CONSUMED", HttpStatus.CONFLICT);
                var paid = checkout.readPayments(c.getOrderId());
                if (!samePayments(paid, command.payments()))
                    throw error("CART_CHECKOUT_IDEMPOTENCY_CONFLICT", HttpStatus.CONFLICT);
                return new CheckoutResult(view(c), c.getOrderId(),
                        checkout.orderCode(c.getOrderId()), paid, false);
            }
            if (!"FROZEN".equals(c.getStatus()))
                throw error("CART_NOT_FROZEN", HttpStatus.CONFLICT);
            if (expireIfDue(c, a))
                throw error("CART_FROZEN_EXPIRED", HttpStatus.CONFLICT);
            version(c, command.expectedVersion());
            if (!command.preparationId().equals(c.getPreparationId()))
                throw error("CART_PREPARATION_CHANGED", HttpStatus.CONFLICT);
            var evidence = preparation(c);
            calculation.validateFrozenTax(c.getMerchantId(),c.getStoreId(),evidence);
            var payments = validatePayments(command.payments(), evidence.total(), c.getCustomerId());
            customer(a, c.getStoreId(), c.getCustomerId());
            var order = checkout.confirmFrozenCheckout(new PreparedCartCheckout(c, evidence), payments);
            if (!a.keycloakUserId().equals(order.getCashierKeycloakUserId())
                    || !c.getMerchantId().equals(order.getMerchantId())
                    || !c.getStoreId().equals(order.getStoreId())
                    || order.getTotalAmount().compareTo(evidence.total()) != 0
                    || !evidence.frozenOrderId().equals(order.getId()))
                throw error("CART_ORDER_RESULT_MISMATCH", HttpStatus.CONFLICT);
            c.setTerminalFromVersion(c.getVersion());
            c.setOrderId(order.getId());
            c.setStatus("CONSUMED");
            changed(c, a, "CHECKOUT");
            return new CheckoutResult(view(c), order.getId(), order.getOrderCode(), payments, false);
        });
    }

    /**
     * Chuan hoa + kiem tra thanh toan ket hop: 1-2 phan, phuong thuc
     * khac nhau thuoc CASH/MANUAL_TRANSFER/DEBT, so tien duong scale 2,
     * tong bang tong don; tong 0 duoc phep khong phan thanh toan.
     * Phan DEBT bat buoc co khach hang tren gio.
     */
    static List<Payment> validatePayments(List<Payment> payments, BigDecimal total, String customerId) {
        if (total == null || total.signum() < 0)
            throw error("CART_INVALID_CHECKOUT_TOTAL", HttpStatus.CONFLICT);
        var list = payments == null ? List.<Payment>of() : payments;
        if (total.signum() == 0) {
            if (!list.isEmpty())
                throw error("CART_PAYMENT_TOTAL_MISMATCH", HttpStatus.BAD_REQUEST);
            return List.of();
        }
        if (list.isEmpty() || list.size() > 2)
            throw error("CART_PAYMENT_COUNT_INVALID", HttpStatus.BAD_REQUEST);
        Set<String> methods = new HashSet<>();
        List<Payment> normalized = new ArrayList<>();
        BigDecimal sum = BigDecimal.ZERO;
        for (var p : list) {
            if (p == null || p.method() == null || p.amount() == null)
                throw error("CART_PAYMENT_INVALID", HttpStatus.BAD_REQUEST);
            String method = p.method().trim().toUpperCase(Locale.ROOT);
            if (!Set.of("CASH", "MANUAL_TRANSFER", "DEBT").contains(method) || !methods.add(method))
                throw error("CART_PAYMENT_METHOD_INVALID", HttpStatus.BAD_REQUEST);
            if (p.amount().signum() <= 0 || p.amount().stripTrailingZeros().scale() > 2)
                throw error("CART_PAYMENT_AMOUNT_INVALID", HttpStatus.BAD_REQUEST);
            if ("DEBT".equals(method) && (customerId == null || customerId.isBlank()))
                throw error("CART_DEBT_CUSTOMER_REQUIRED", HttpStatus.BAD_REQUEST);
            var amount = p.amount().setScale(2, RoundingMode.UNNECESSARY);
            sum = sum.add(amount);
            normalized.add(new Payment(method, amount,
                    p.reference() == null || p.reference().isBlank() ? null : p.reference().trim()));
        }
        if (sum.compareTo(total) != 0)
            throw error("CART_PAYMENT_TOTAL_MISMATCH", HttpStatus.BAD_REQUEST);
        return List.copyOf(normalized);
    }

    private static boolean samePayments(List<Payment> recorded, List<Payment> requested) {
        if (recorded == null || requested == null || recorded.size() != requested.size())
            return false;
        for (int i = 0; i < recorded.size(); i++) {
            var r = recorded.get(i);
            var q = requested.get(i);
            if (q == null || q.method() == null || q.amount() == null
                    || !r.method().equalsIgnoreCase(q.method().trim())
                    || r.amount().compareTo(q.amount()) != 0)
                return false;
        }
        return true;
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
        clearFrozen(c);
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

    private void auditSystem(OrderCart c, String action) {
        var e = new OrderCartEvent();
        e.setId(UUID.randomUUID());
        e.setCartId(c.getId());
        e.setCartVersion(c.getVersion());
        e.setAction(action);
        e.setActorId("SYSTEM:FROZEN_EXPIRY");
        e.setMembershipId(c.getMembershipId());
        e.setMembershipDomain(c.getMembershipDomain());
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
        boolean readable = Set.of("ACTIVE", "PREPARED", "FROZEN").contains(c.getStatus())
                && (c.getExpiresAt() == null || c.getExpiresAt().isAfter(Instant.now()));
        Map<UUID, LineCalculation> calculations = Map.of();
        Totals totals = null;
        if (readable && !active.isEmpty()) {
            if (calculated != null) {
                calculations = calculated.lines();
                totals = calculated.totals();
            } else if ("PREPARED".equals(c.getStatus()) || "FROZEN".equals(c.getStatus())) {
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
        Map<String, List<AvailableUnit>> availableUnits =
                availableUnitsByProduct(c.getMerchantId(), all);
        List<Line> result = new ArrayList<>();
        for (var l : all) {
            result.add(new Line(l.getId(), l.getProductId(), l.getQuantity(), l.getStatus(),
                    l.getVersion() == null ? 0 : l.getVersion(), l.getQuantityRevision(),
                    l.getSnapshotId(), l.getEvaluationId(), null, l.getConfigurationId(),
                    l.getUnitCode(), l.getConversionRate(), l.getBaseUnitCode(),
                    l.getBaseQuantity(), calculations.get(l.getId()),
                    availableUnits.getOrDefault(l.getProductId(), List.of())));
        }
        return new View(c.getId(), c.getMerchantId(), c.getStoreId(), c.getMembershipId(),
                c.getMembershipDomain(), c.getCreatorId(), c.getCustomerId(), c.getStatus(),
                c.getVersion(), c.getCreatedAt(), c.getUpdatedAt(), c.getExpiresAt(),
                c.getPreparationId(), c.getOrderId(), result, totals,
                c.getFrozenExpiresAt(), c.getReservationId(), c.getFrozenOrderId(),
                CartContracts.calculateRemainingSeconds(c.getFrozenExpiresAt(), Instant.now()));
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
                currency == null ? "VND" : currency, CartCalculationService.directVat(lines));
    }
}
