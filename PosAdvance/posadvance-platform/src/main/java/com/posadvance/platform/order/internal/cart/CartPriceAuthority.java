package com.posadvance.platform.order.internal.cart;

import com.posadvance.platform.catalog.api.cart.CartPriceAuthorityApi;
import com.posadvance.platform.catalog.api.cart.CartPriceSnapshotApi;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.*;
import org.springframework.http.HttpStatus;
import jakarta.persistence.*;
import java.util.*;

/**
 * No Pricing service dependency: source locks precede Product/Pricing reads; no
 * bean cycle.
 */
@Component
@RequiredArgsConstructor
class CartPriceAuthority implements CartPriceAuthorityApi {
    private final CartAccess access;
    private final OrderCartLineRepository lines;
    private final EntityManager em;

    @Transactional(propagation = Propagation.MANDATORY)
    public void requireAuthorizedLine(CartPriceSnapshotApi.Line request, Operation op) {
        verify(request, op, null);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void requireAuthorizedLineRevision(CartPriceSnapshotApi.Line request, Operation op, long revision) {
        verify(request, op, revision);
    }

    private void verify(CartPriceSnapshotApi.Line request, Operation op, Long revision) {
        if (request == null || op == null)
            throw CartAccess.denied();
        final UUID cart, line;
        try {
            cart = UUID.fromString(request.cartId());
            line = UUID.fromString(request.lineId());
        } catch (RuntimeException ex) {
            throw CartAccess.denied();
        }
        access.locked(cart, (c, a) -> {
            CartAccess.open(c);
            if (request.cartVersion() == null || request.cartVersion() < 1 || request.cartVersion() != c.getVersion()) {
                throw CartAccess.error("CART_VERSION_CHANGED", HttpStatus.CONFLICT);
            }

            if (!Objects.equals(c.getMerchantId(), request.merchantId())
                    || !Objects.equals(c.getStoreId(), request.storeId())
                    || (op == Operation.FREEZE && !"ACTIVE".equals(c.getStatus()))) {
                throw CartAccess.denied();
            }

            var l = lines.lockedLines(c.getId()).stream().filter(x -> x.getId().equals(line)).findFirst()
                    .orElseThrow(CartAccess::denied);

            em.refresh(l, LockModeType.PESSIMISTIC_WRITE);

            if (!"ACTIVE".equals(l.getStatus()) || !Objects.equals(l.getProductId(), request.productId())
                    || request.quantity() == null || l.getQuantity().compareTo(request.quantity()) != 0
                    || l.getQuantityRevision() < 1 || (revision != null && l.getQuantityRevision() != revision)) {
                throw CartAccess.error("CART_LINE_AUTHORITY_MISMATCH", HttpStatus.CONFLICT);
            }

            return null;
        });
    }
}
