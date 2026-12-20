package com.posadvance.platform.order.api.cart;
import com.posadvance.platform.order.api.cart.CartContracts.*;
import org.springframework.data.domain.Page;
import java.util.UUID;
/** Current selected membership and persisted creator own the cart. No client merchant/owner override. */
public interface CartApi {
    View create(Create command);
    View get(UUID cartId);
    Page<Summary> active(String storeId,int page,int size);
    /** Gio hien hanh duy nhat theo (Diem, thu ngan), FROZEN truoc ACTIVE (6B-1-BE). */
    CurrentCart current(String storeId);
    View add(UUID cartId,Add command);
    View quantity(UUID cartId,UUID lineId,Quantity command);
    View remove(UUID cartId,UUID lineId,long expectedVersion);
    View customer(UUID cartId,Customer command);
    View cancel(UUID cartId,long expectedVersion);
    Preparation prepare(UUID cartId,long expectedVersion);
    /** Freeze 6A-4a: evidence + promotion claim + inventory hold TTL 15 phut, thu tu khoa toan cuc. */
    Frozen freeze(UUID cartId,long expectedVersion);
    /** Unfreeze: release hold + claim idempotent, gio ve ACTIVE de sua tiep. */
    View unfreeze(UUID cartId,long expectedVersion);
    /** Atomic local CASH Order creation + consumption. Does not confirm payment or call a provider. */
    View consume(UUID cartId,Consume command);
    /** 6A-4b: confirm/fulfill gio FROZEN, thanh toan ket hop toi da 2 phuong thuc. */
    CheckoutResult checkout(UUID cartId,Checkout command);
}
