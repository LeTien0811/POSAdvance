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
    public String merchantId(){return cart.getMerchantId();}
    public String storeId(){return cart.getStoreId();}
    public CreateOrderRequest request(){return CreateOrderRequest.builder().storeId(cart.getStoreId()).customerId(cart.getCustomerId()).paymentMethod("CASH")
        .items(preparation.lines().stream().map(l->new CreateOrderItemRequest(l.productId(),l.quantity(),null,l.unitCode())).toList()).build();}
}
