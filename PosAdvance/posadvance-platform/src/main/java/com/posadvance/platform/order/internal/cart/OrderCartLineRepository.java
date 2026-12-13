package com.posadvance.platform.order.internal.cart;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;
import java.util.*;
interface OrderCartLineRepository extends JpaRepository<OrderCartLine,UUID> {
    Optional<OrderCartLine> findByCartIdAndRequestKey(UUID cart,String key);
    @Lock(LockModeType.PESSIMISTIC_WRITE) @Query("select l from OrderCartLine l where l.cartId=:cart order by l.id")
    List<OrderCartLine> lockedLines(@Param("cart") UUID cart);
}
