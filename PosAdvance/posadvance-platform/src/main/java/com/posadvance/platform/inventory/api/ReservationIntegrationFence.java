package com.posadvance.platform.inventory.api;
import java.util.*;
import com.posadvance.platform.inventory.api.InventoryHoldApi.Line;
/** Required source-owner coordination. No production allow-all implementation is supplied.
 * Must prove legacy stock writers respect holds, lock actual reference lifecycle and Product tracking before balances,
 * and establish payment success for COMMIT / safe non-settlement or compensated stock for RELEASE.
 * Inventory never imports Order/Finance internals or infers finality from a SALE movement.
 * REPLAY revalidates source ownership/access only for an already immutable terminal result; never authorizes a new transition.
 * Same transaction only, no network; no new earlier-rank lock may be acquired after Inventory balances.
 */
public interface ReservationIntegrationFence {
    default boolean hasOrderAuthority(java.util.UUID orderId){return false;}
    enum Operation { HOLD, COMMIT, RELEASE, REPLAY }
    void requireReady(String merchantId,String storeId,String referenceType,UUID referenceId,long referenceVersion,List<Line> lines,Operation operation,UUID orderId);
}
