package com.posadvance.platform.order.internal.cart;
import com.posadvance.platform.order.api.cart.CartContracts.*;
import com.posadvance.platform.order.internal.dto.request.*;
import com.posadvance.platform.common.security.SecurityUtils;
import jakarta.persistence.*;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.http.HttpStatus;
/** Minted only by the locked Cart application service. Not an HTTP DTO or a bearer authorization token. */
public final class PreparedCartCheckout {
    private final OrderCart cart;
    private final Preparation preparation;
    PreparedCartCheckout(OrderCart cart,Preparation preparation){this.cart=cart;this.preparation=preparation;}
    public Preparation requireLocked(EntityManager em){
        if(!TransactionSynchronizationManager.isActualTransactionActive() || TransactionSynchronizationManager.isCurrentTransactionReadOnly()
            || !em.contains(cart) || em.getLockMode(cart)!=LockModeType.PESSIMISTIC_WRITE || !"PREPARED".equals(cart.getStatus())
            || !preparation.id().equals(cart.getPreparationId()) || preparation.cartVersion()!=cart.getVersion()
            || !cart.getId().equals(preparation.cartId()) || !cart.getCreatorId().equals(SecurityUtils.getCurrentKeycloakUserId()))throw CartAccess.error("CART_CHECKOUT_PROOF_INVALID",HttpStatus.CONFLICT);
        CartAccess.open(cart);return preparation;
    }
    /** 6A-4b: chung minh gio FROZEN con han, dung evidence/version/creator trong cung transaction. */
    public Preparation requireFrozenLocked(EntityManager em){
        if(!TransactionSynchronizationManager.isActualTransactionActive() || TransactionSynchronizationManager.isCurrentTransactionReadOnly()
            || !em.contains(cart) || em.getLockMode(cart)!=LockModeType.PESSIMISTIC_WRITE || !"FROZEN".equals(cart.getStatus())
            || cart.getFrozenExpiresAt()==null || !cart.getFrozenExpiresAt().isAfter(java.time.Instant.now())
            || !preparation.id().equals(cart.getPreparationId()) || preparation.cartVersion()!=cart.getVersion()
            || !cart.getId().equals(preparation.cartId()) || !cart.getCreatorId().equals(SecurityUtils.getCurrentKeycloakUserId())
            || preparation.frozenOrderId()==null || !preparation.frozenOrderId().equals(cart.getFrozenOrderId())
            || !java.util.Objects.equals(preparation.reservationId(),cart.getReservationId()))
            throw CartAccess.error("CART_FROZEN_CHECKOUT_PROOF_INVALID",HttpStatus.CONFLICT);
        // Gio FROZEN khong con la gio mo: han thanh toan la frozenExpiresAt
        // da kiem o tren, khong goi CartAccess.open (chi nhan ACTIVE/PREPARED).
        return preparation;
    }
    public String customerId(){return cart.getCustomerId();}
    public String merchantId(){return cart.getMerchantId();}
    public String storeId(){return cart.getStoreId();}
    public CreateOrderRequest request(){return CreateOrderRequest.builder().storeId(cart.getStoreId()).customerId(cart.getCustomerId()).paymentMethod("CASH")
        .items(preparation.lines().stream().map(l->new CreateOrderItemRequest(l.productId(),l.quantity(),null,l.unitCode())).toList()).build();}
}
