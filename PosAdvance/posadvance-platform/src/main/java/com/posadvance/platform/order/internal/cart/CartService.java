package com.posadvance.platform.order.internal.cart;

import com.posadvance.platform.common.exception.BusinessException;

import com.posadvance.platform.order.api.cart.*;
import com.posadvance.platform.order.api.cart.CartContracts.*;
import com.posadvance.platform.catalog.api.cart.CartPriceSnapshotApi;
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
    private final CartPriceSnapshotApi pricing;
    private final org.springframework.beans.factory.ObjectProvider<com.posadvance.platform.product.api.ProductApi> productsProvider;
    private final org.springframework.beans.factory.ObjectProvider<com.posadvance.platform.product.api.ProductConfigurationApi> configurationsProvider;

    /**
     * Lấy bean ProductApi thật do module sở hữu cung cấp.
     *
     * <p>BLOCKED_DECISION: contract này chưa có implementation đã chốt nguồn
     * dữ liệu/tenant scope, nên consumer chỉ giữ ObjectProvider để Spring
     * context khởi động được. Thiếu bean (hoặc có nhiều bean) thì dừng ngay
     * tại điểm dùng với lỗi 503 PRODUCT_PROVIDER_UNAVAILABLE: không trả dữ liệu giả, không bỏ qua
     * kiểm tra tenant/permission và không để NullPointerException che lỗi.
     * Khi module sở hữu có implementation thật, helper này tự nhận bean đó.</p>
     */
    private com.posadvance.platform.product.api.ProductApi products() {
        com.posadvance.platform.product.api.ProductApi provider = productsProvider == null ? null : productsProvider.getIfUnique();
        if (provider == null) {
            throw new BusinessException("PRODUCT_PROVIDER_UNAVAILABLE", HttpStatus.SERVICE_UNAVAILABLE);
        }
        return provider;
    }

    /**
     * Lấy bean ProductConfigurationApi thật do module sở hữu cung cấp.
     *
     * <p>BLOCKED_DECISION: contract này chưa có implementation đã chốt nguồn
     * dữ liệu/tenant scope, nên consumer chỉ giữ ObjectProvider để Spring
     * context khởi động được. Thiếu bean (hoặc có nhiều bean) thì dừng ngay
     * tại điểm dùng với lỗi 503 PRODUCT_CONFIGURATION_PROVIDER_UNAVAILABLE: không trả dữ liệu giả, không bỏ qua
     * kiểm tra tenant/permission và không để NullPointerException che lỗi.
     * Khi module sở hữu có implementation thật, helper này tự nhận bean đó.</p>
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
        return access.locked(id, (c, a) -> {
            open(c);
            var current = lockedLines(c);
            var prior = lines.findByCartIdAndRequestKey(id, command.requestKey());
            if (prior.isPresent()) {
                var l = prior.get();
                if (!l.getProductId().equals(command.productId()) || l.getInitialQuantity().compareTo(qty) != 0)
                    throw error("CART_IDEMPOTENCY_CONFLICT", HttpStatus.CONFLICT);
                return view(c);
            }
            version(c, command.expectedVersion());
            if (current.stream().filter(l -> "ACTIVE".equals(l.getStatus())).count() >= 100)
                throw error("CART_LINE_LIMIT", HttpStatus.BAD_REQUEST);
            product(c, command.productId());
            invalidate(c);
            carts.flush();
            var l = new OrderCartLine();
            l.setId(UUID.randomUUID());
            l.setCartId(c.getId());
            l.setRequestKey(command.requestKey());
            l.setProductId(command.productId());
            l.setQuantity(qty);
            l.setInitialQuantity(qty);
            l.setStatus("ACTIVE");
            l.setQuantityRevision(1);
            l.setConfigurationId(configurations().pinCurrent(c.getMerchantId(), c.getStoreId(), l.getProductId()).id());
            lines.saveAndFlush(l);
            var frozen = pricing.freeze(priceLine(c, l));
            l.setSnapshotId(frozen.snapshotId());
            lines.flush();
            var evaluation = pricing.evaluate(priceLine(c, l), l.getQuantityRevision());
            link(l, evaluation);
            lines.flush();
            changed(c, a, "ADD_ITEM");
            return view(c);
        });
    }

    public View quantity(UUID id, UUID lineId, Quantity command) {
        if (command == null)
            throw error("CART_INVALID_ITEM", HttpStatus.BAD_REQUEST);
        var qty = quantity(command.quantity());
        return access.locked(id, (c, a) -> {
            open(c);
            version(c, command.expectedVersion());
            var l = activeLine(c, lineId);
            if (l.getQuantity().compareTo(qty) == 0)
                return view(c);
            product(c, l.getProductId());
            invalidate(c);
            l.setQuantity(qty);
            l.setQuantityRevision(Math.addExact(l.getQuantityRevision(), 1));
            carts.flush();
            lines.flush();
            var evaluation = pricing.evaluate(priceLine(c, l), l.getQuantityRevision());
            link(l, evaluation);
            lines.flush();
            changed(c, a, "UPDATE_QUANTITY");
            return view(c);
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
            List<PreparedLine> evidence = new ArrayList<>();
            BigDecimal total = BigDecimal.ZERO;
            for (var l : active.stream().sorted(Comparator.comparing(OrderCartLine::getProductId)).toList())
                configurations().requirePinned(c.getMerchantId(), c.getStoreId(), l.getProductId(),
                        l.getConfigurationId());
            for (var l : active) {
                product(c, l.getProductId());
                var e = pricing.requireCheckoutEvaluation(priceLine(c, l), l.getQuantityRevision());
                requireLink(l, e);
                evidence.add(new PreparedLine(l.getId(), l.getProductId(), l.getQuantity(), e.snapshotId(), e.id(),
                        l.getQuantityRevision(), json(e.quote()), l.getConfigurationId()));
                total = total.add(e.quote().getLineTotal());
            }
            c.setPreparationId(UUID.randomUUID());
            c.setStatus("PREPARED");
            changed(c, a, "PREPARE_CHECKOUT");
            var value = new Preparation(c.getPreparationId(), id, c.getVersion(), "VND", total, Instant.now(),
                    evidence);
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
            for (var l : active) {
                product(c, l.getProductId());
                var e = pricing.requireCheckoutEvaluation(priceLine(c, l), l.getQuantityRevision());
                requireLink(l, e);
                if (evidence.lines().stream()
                        .noneMatch(p -> p.lineId().equals(l.getId()) && p.evaluationId().equals(e.id())
                                && p.snapshotId().equals(e.snapshotId())
                                && p.quantityRevision() == l.getQuantityRevision()
                                && p.quantity().compareTo(l.getQuantity()) == 0 && p.quoteJson().equals(json(e.quote()))
                                && Objects.equals(p.configurationId(), l.getConfigurationId())))
                    throw error("CART_PREPARATION_CHANGED", HttpStatus.CONFLICT);
            }
            // All source/Cart/Pricing reads precede Inventory. No provider call is made.
            // Local failure rolls back both Order and Cart.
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

    private void product(OrderCart c, String id) {
        var p = products().getProductSummaryById(id)
                .orElseThrow(() -> error("CART_PRODUCT_UNAVAILABLE", HttpStatus.CONFLICT));
        var enabled = products().checkProductsEnabledAtStore(c.getStoreId(), List.of(id));
        if (!c.getMerchantId().equals(p.merchantId()) || !id.equals(p.productId()) || !p.isActive()
                || (p.storeId() != null && !c.getStoreId().equals(p.storeId())) || blank(p.unitCode())
                || enabled == null || !Boolean.TRUE.equals(enabled.get(id)))
            throw error("CART_PRODUCT_UNAVAILABLE", HttpStatus.CONFLICT);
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

    private CartPriceSnapshotApi.Line priceLine(OrderCart c, OrderCartLine l) {
        return new CartPriceSnapshotApi.Line(c.getId().toString(), l.getId().toString(), c.getMerchantId(),
                c.getStoreId(), l.getProductId(), l.getQuantity(), c.getVersion());
    }

    private void requireLink(OrderCartLine l, CartPriceSnapshotApi.Evaluation e) {
        if (!Objects.equals(l.getSnapshotId(), e.snapshotId()) || !Objects.equals(l.getEvaluationId(), e.id())
                || l.getEvaluationRevision() != l.getQuantityRevision()
                || e.quantityRevision() != l.getQuantityRevision())
            throw error("CART_PRICE_LINK_CHANGED", HttpStatus.CONFLICT);
    }

    private void link(OrderCartLine l, CartPriceSnapshotApi.Evaluation e) {
        if (!Objects.equals(l.getSnapshotId(), e.snapshotId()))
            throw error("CART_PRICE_LINK_CHANGED", HttpStatus.CONFLICT);
        l.setEvaluationId(e.id());
        l.setEvaluationRevision(e.quantityRevision());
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
        var all = lockedLines(c);
        List<Line> result = new ArrayList<>();
        boolean readable = Set.of("ACTIVE", "PREPARED").contains(c.getStatus())
                && (c.getExpiresAt() == null || c.getExpiresAt().isAfter(Instant.now()));
        for (var l : all) {
            com.posadvance.platform.catalog.api.dto.PriceQuoteResponse quote = null;
            if (readable && "ACTIVE".equals(l.getStatus())) {
                var e = pricing.requireEvaluation(priceLine(c, l), l.getQuantityRevision());
                requireLink(l, e);
                quote = e.quote();
            }
            result.add(new Line(l.getId(), l.getProductId(), l.getQuantity(), l.getStatus(),
                    l.getVersion() == null ? 0 : l.getVersion(), l.getQuantityRevision(), l.getSnapshotId(),
                    l.getEvaluationId(), quote, l.getConfigurationId()));
        }
        return new View(c.getId(), c.getMerchantId(), c.getStoreId(), c.getMembershipId(), c.getMembershipDomain(),
                c.getCreatorId(), c.getCustomerId(), c.getStatus(), c.getVersion(), c.getCreatedAt(), c.getUpdatedAt(),
                c.getExpiresAt(), c.getPreparationId(), c.getOrderId(), result);
    }
}
