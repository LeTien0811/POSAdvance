package com.posadvance.platform.order.internal.cart;

import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.order.api.cart.CartContracts.Preparation;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.*;

class PreparedCartCheckoutTest {
    @BeforeEach
    void openTransaction() {
        TransactionSynchronizationManager.initSynchronization();
        TransactionSynchronizationManager.setActualTransactionActive(true);
        TransactionSynchronizationManager.setCurrentTransactionReadOnly(false);
    }

    @AfterEach
    void clearTransaction() {
        TransactionSynchronizationManager.clear();
    }

    @Test
    void frozenCartWithinTtlPassesProofWithoutOpenCartCheck() {
        UUID cartId = UUID.randomUUID();
        UUID preparationId = UUID.randomUUID();
        UUID frozenOrderId = UUID.randomUUID();
        Instant frozenExpiresAt = Instant.now().plusSeconds(900);
        OrderCart cart = new OrderCart();
        cart.setId(cartId);
        cart.setCreatorId("cashier-1");
        cart.setStatus("FROZEN");
        cart.setVersion(4);
        cart.setPreparationId(preparationId);
        cart.setFrozenOrderId(frozenOrderId);
        cart.setFrozenExpiresAt(frozenExpiresAt);
        // Han gio mo da qua khong duoc chan checkout: han ap dung la frozenExpiresAt.
        cart.setExpiresAt(Instant.now().minusSeconds(60));
        Preparation preparation = new Preparation(preparationId, cartId, 4, "VND",
                new BigDecimal("110000"), Instant.now(), List.of(), frozenExpiresAt,
                null, frozenOrderId, List.of());
        EntityManager em = mock(EntityManager.class);
        when(em.contains(cart)).thenReturn(true);
        when(em.getLockMode(cart)).thenReturn(LockModeType.PESSIMISTIC_WRITE);

        try (MockedStatic<SecurityUtils> security = mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentKeycloakUserId).thenReturn("cashier-1");
            assertSame(preparation, new PreparedCartCheckout(cart, preparation).requireFrozenLocked(em));
        }
    }
}
