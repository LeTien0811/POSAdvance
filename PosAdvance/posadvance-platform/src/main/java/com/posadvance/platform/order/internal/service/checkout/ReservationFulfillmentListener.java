package com.posadvance.platform.order.internal.service.checkout;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.*;
/** No scheduler. A crash leaves durable PENDING_COMMIT; authorized CASH retry can re-emit the wake-up.
 * Failure in the isolated Inventory transaction never fabricates a failed/rolled-back CASH collection.
 */
@Component @RequiredArgsConstructor @Slf4j
class ReservationFulfillmentListener {
    private final ReservationOrderLifecycle lifecycle;
    @TransactionalEventListener(phase=TransactionPhase.AFTER_COMMIT)
    public void complete(ReservationFulfillmentRequested e){
        try{lifecycle.complete(e.orderId());}
        catch(RuntimeException failure){
            log.warn("Inventory fulfillment requires reconciliation for Order {} ({})",e.orderId(),failure.getClass().getSimpleName());
            try{lifecycle.blocked(e.orderId());}
            catch(RuntimeException unavailable){log.warn("Durable pending fulfillment retained for Order {} ({})",e.orderId(),unavailable.getClass().getSimpleName());}
        }
    }
}
