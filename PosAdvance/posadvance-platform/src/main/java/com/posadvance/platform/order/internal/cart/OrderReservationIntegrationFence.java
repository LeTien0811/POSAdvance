package com.posadvance.platform.order.internal.cart;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.inventory.api.ReservationIntegrationFence;
import com.posadvance.platform.inventory.api.InventoryHoldApi.Line;
import com.posadvance.platform.product.api.ProductTrackingLeaseApi;
import com.posadvance.platform.product.api.enums.InventoryTrackingMode;
import com.posadvance.platform.finance.api.ReservationPaymentSafetyApi;
import com.posadvance.platform.order.internal.repository.OrderRepository;
import com.posadvance.platform.common.context.*;
import com.posadvance.platform.common.spi.*;
import jakarta.persistence.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import java.util.*;

/**
 * Source-owned lifecycle coordination. No Inventory/Finance internal imports
 * and no network or detached status check.
 */
@Component
@RequiredArgsConstructor
class OrderReservationIntegrationFence implements ReservationIntegrationFence {
    private final CartAccess access;
    private final OrderCartLineRepository cartLines;
    private final OrderRepository orders;
    private final ObjectProvider<ProductTrackingLeaseApi> trackingProvider;

    /**
     * Lấy bean ProductTrackingLeaseApi thật do module sở hữu cung cấp.
     *
     * <p>
     * BLOCKED_DECISION: contract này chưa có implementation đã chốt nguồn
     * dữ liệu/tenant scope, nên consumer chỉ giữ ObjectProvider để Spring
     * context khởi động được. Thiếu bean (hoặc có nhiều bean) thì dừng ngay
     * tại điểm dùng với lỗi 503 PRODUCT_TRACKING_LEASE_PROVIDER_UNAVAILABLE: không
     * trả dữ liệu giả, không bỏ qua
     * kiểm tra tenant/permission và không để NullPointerException che lỗi.
     * Khi module sở hữu có implementation thật, helper này tự nhận bean đó.
     * </p>
     */
    private ProductTrackingLeaseApi tracking() {
        ProductTrackingLeaseApi provider = trackingProvider == null ? null
                : trackingProvider.getIfUnique();
        if (provider == null) {
            throw new BusinessException("PRODUCT_TRACKING_LEASE_PROVIDER_UNAVAILABLE", HttpStatus.SERVICE_UNAVAILABLE);
        }
        return provider;
    }

    private final ReservationPaymentSafetyApi payment;
    private final AuthorizationFenceApi authorization;
    private final EntityManager em;

    @Override
    public boolean hasOrderAuthority(UUID id) {
        return OrderReservationAuthority.current(id, em) != null;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void requireReady(String merchant, String store, String type, UUID reference, long revision,
            List<Line> lines, Operation operation, UUID orderId) {
        if (merchant == null || store == null || reference == null || revision < 1 || lines == null || lines.isEmpty()
                || operation == null)
            throw CartAccess.denied();
        Set<UUID> sourceIds = new HashSet<>();
        for (var line : lines)
            if (line == null || line.sourceLineId() == null || !sourceIds.add(line.sourceLineId())
                    || line.productId() == null || line.quantity() == null || line.quantity().signum() <= 0)
                throw CartAccess.denied();
        if ("ORDER".equals(type) && hasOrderAuthority(reference)) {
            var o = OrderReservationAuthority.current(reference, em);
            if (!merchant.equals(o.getMerchantId()) || !store.equals(o.getStoreId())
                    || !reference.equals(o.getReservationId())
                    || (orderId != null && !reference.equals(orderId)))
                throw CartAccess.denied();
            var physical = o.getItems().stream().filter(i -> !"UNTRACKED".equals(i.getInventoryTrackingMode()))
                    .toList();
            if (physical.size() != lines.size())
                throw CartAccess.denied();
            for (var l : lines)
                if (physical.stream()
                        .noneMatch(i -> i.getId().equals(l.sourceLineId())
                                && i.getMerchantProductId().equals(l.productId())
                                && i.getQuantity().compareTo(l.quantity()) == 0
                                && Objects.equals(i.getConfigurationId(), l.configurationId())))
                    throw CartAccess.denied();
            if (operation == Operation.HOLD) {
                if (o.getStatus() != com.posadvance.platform.order.internal.enums.OrderStatus.AWAITING_PAYMENT
                        || !"HELD".equals(o.getInventoryFulfillmentStatus()))
                    throw CartAccess.denied();
            } else if (operation == Operation.COMMIT)
                payment.requirePaidCash(reference.toString(), merchant, store);
            else if (operation == Operation.RELEASE)
                payment.requireUnpaidCashRelease(reference.toString(), merchant, store);
            return;
        }
        if (operation == Operation.HOLD && !"CART".equals(type))
            throw CartAccess.error("RESERVATION_ACCEPTED_CHECKOUT_AUTHORITY_REQUIRED", HttpStatus.CONFLICT);
        if ("CART".equals(type)) {
            access.locked(reference, (cart, actor) -> {
                if (!merchant.equals(cart.getMerchantId()) || !store.equals(cart.getStoreId())
                        || revision > cart.getVersion())
                    throw CartAccess.denied();
                if (operation == Operation.REPLAY) {
                    if (!Objects.equals(cart.getOrderId(), orderId))
                        throw CartAccess.denied();
                    return null;
                }
                if (operation == Operation.HOLD) {
                    if (!"FROZEN".equals(cart.getStatus())
                            || cart.getFrozenExpiresAt() == null
                            || !cart.getFrozenExpiresAt().isAfter(java.time.Instant.now()))
                        throw CartAccess.error("CART_NOT_FROZEN", HttpStatus.CONFLICT);
                    CartAccess.version(cart, revision);
                    matchCart(cart, lines);
                    tracked(merchant, store, lines);
                } else if (operation == Operation.COMMIT && cart.getOrderId() == null) {
                    // 6A-4b: commit hold CART trong transaction checkout
                    // frozen. Gio con FROZEN con han, orderId dung
                    // frozenOrderId (claim da chot o Freeze), dong hold
                    // khop snapshot gio, don da ghi allocation du tong
                    // trong cung transaction thi moi cho tru ton.
                    if (!"FROZEN".equals(cart.getStatus())
                            || cart.getFrozenExpiresAt() == null
                            || !cart.getFrozenExpiresAt().isAfter(java.time.Instant.now())
                            || orderId == null || !orderId.equals(cart.getFrozenOrderId()))
                        throw CartAccess.error("RESERVATION_REFERENCE_NOT_SAFE", HttpStatus.CONFLICT);
                    matchCart(cart, lines);
                    tracked(merchant, store, lines);
                    var order = orders.findByIdWithLock(orderId).orElseThrow(CartAccess::denied);
                    em.refresh(order, LockModeType.PESSIMISTIC_WRITE);
                    if (!merchant.equals(order.getMerchantId()) || !store.equals(order.getStoreId())
                            || !actor.keycloakUserId().equals(order.getCashierKeycloakUserId())
                            || order.getStatus() != com.posadvance.platform.order.internal.enums.OrderStatus.COMPLETED)
                        throw CartAccess.denied();
                    var allocations = em.createQuery(
                            "select a from OrderPaymentAllocation a where a.order.id = :orderId",
                            com.posadvance.platform.order.internal.entity.OrderPaymentAllocation.class)
                            .setParameter("orderId", orderId).getResultList();
                    java.math.BigDecimal paid = java.math.BigDecimal.ZERO;
                    for (var a : allocations) {
                        paid = paid.add(a.getAmount());
                        if (a.getPaymentMethod() == com.posadvance.platform.order.internal.enums.PaymentMethod.DEBT
                                && (order.getCustomerId() == null || order.getCustomerId().isBlank()))
                            throw CartAccess.error("CART_DEBT_CUSTOMER_REQUIRED", HttpStatus.CONFLICT);
                    }
                    if (paid.compareTo(order.getTotalAmount()) != 0)
                        throw CartAccess.error("CART_PAYMENT_TOTAL_MISMATCH", HttpStatus.CONFLICT);
                } else if (cart.getOrderId() == null) {
                    if (operation != Operation.RELEASE
                            || !Set.of("ACTIVE", "PREPARED", "FROZEN", "CANCELLED").contains(cart.getStatus()) || orderId != null)
                        throw CartAccess.error("RESERVATION_REFERENCE_NOT_SAFE", HttpStatus.CONFLICT);
                    // The locked Cart cannot concurrently consume/create an Order. Old line
                    // revisions may be released safely.
                } else {
                    if (!"CONSUMED".equals(cart.getStatus()) || !cart.getOrderId().equals(orderId))
                        throw CartAccess.denied();
                    if (operation == Operation.COMMIT)
                        tracked(merchant, store, lines);
                    checkOrder(merchant, store, orderId, lines, operation, actor, null);
                }
                return null;
            });
        } else if ("ORDER".equals(type)) {
            // Legacy Orders already performed physical deduction: creating another hold
            // would double reserve them.
            if (operation == Operation.HOLD)
                throw CartAccess.error("LEGACY_ORDER_HOLD_CUTOVER_REQUIRED", HttpStatus.CONFLICT);
            if (!reference.equals(orderId))
                throw CartAccess.denied();
            var actor = access.actor(store);
            if (!merchant.equals(actor.merchantId()))
                throw CartAccess.denied();
            authorization.within(merchant, store, List.of(actor), List.of(), List.of(), () -> {
                if (operation == Operation.COMMIT)
                    tracked(merchant, store, lines);
                checkOrder(merchant, store, orderId, lines, operation, access.actor(store), revision);
                return null;
            });
        } else
            throw CartAccess.denied();
    }

    private void matchCart(OrderCart cart, List<Line> requested) {
        var rows = cartLines.lockedLines(cart.getId());
        for (var l : rows)
            em.refresh(l, LockModeType.PESSIMISTIC_WRITE);
        var active = rows.stream().filter(l -> "ACTIVE".equals(l.getStatus())).toList();
        // Hold chi gom dong tracked; SERVICE/untracked khong tao hold
        // nen requested la tap con cua dong ACTIVE trong gio frozen.
        if (requested.size() > active.size())
            throw CartAccess.error("RESERVATION_CART_LINES_CHANGED", HttpStatus.CONFLICT);
        for (var l : requested)
            if (active.stream().noneMatch(a -> a.getId().equals(l.sourceLineId())
                    && a.getProductId().equals(l.productId())
                    && (a.getBaseQuantity() == null ? a.getQuantity() : a.getBaseQuantity()).compareTo(l.quantity()) == 0
                    && Objects.equals(a.getConfigurationId(), l.configurationId())
                    && Objects.equals(a.getUnitCode(), l.unitCode())))
                throw CartAccess.error("RESERVATION_CART_LINES_CHANGED", HttpStatus.CONFLICT);
    }

    private void checkOrder(String merchant, String store, UUID id, List<Line> requested, Operation operation,
            CurrentActorContext actor, Long referenceVersion) {
        var order = orders.findByIdWithLock(id).orElseThrow(CartAccess::denied);
        em.refresh(order, LockModeType.PESSIMISTIC_WRITE);
        if (!merchant.equals(order.getMerchantId()) || !store.equals(order.getStoreId())
                || !actor.keycloakUserId().equals(order.getCashierKeycloakUserId()))
            throw CartAccess.denied();
        if (referenceVersion != null && (order.getVersion() == null || referenceVersion > order.getVersion()))
            throw CartAccess.error("RESERVATION_ORDER_VERSION_CHANGED", HttpStatus.CONFLICT);
        if (operation == Operation.REPLAY)
            return;
        if (order.getItems().size() != requested.size())
            throw CartAccess.error("RESERVATION_ORDER_LINES_CHANGED", HttpStatus.CONFLICT);
        for (var l : requested)
            if (order.getItems().stream().noneMatch(i -> i.getId().equals(l.sourceLineId())
                    && l.productId().equals(i.getMerchantProductId()) && i.getQuantity().compareTo(l.quantity()) == 0))
                throw CartAccess.error("RESERVATION_ORDER_LINES_CHANGED", HttpStatus.CONFLICT);
        if (operation == Operation.COMMIT) {
            payment.requirePaidCash(id.toString(), merchant, store);
        } else
            payment.requireUnpaidCashRelease(id.toString(), merchant, store);
    }

    private void tracked(String merchant, String store, List<Line> lines) {
        var modes = tracking().lockTracking(merchant, store, lines.stream().map(Line::productId).toList());
        for (var line : lines)
            if (modes.get(line.productId()) == null
                    || modes.get(line.productId()) == InventoryTrackingMode.UNTRACKED)
                throw CartAccess.error("RESERVATION_TRACKING_CONTRACT_REQUIRED", HttpStatus.CONFLICT);
    }
}
