package com.posadvance.platform.order.internal.salesreturn.repository;

import com.posadvance.platform.order.internal.salesreturn.entity.ReturnCaseItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Repository
public interface ReturnCaseItemRepository extends JpaRepository<ReturnCaseItem, UUID> {

    List<ReturnCaseItem> findByReturnCaseId(UUID returnCaseId);

    List<ReturnCaseItem> findByOrderItemId(UUID orderItemId);

    @Query("""
        SELECT COALESCE(SUM(i.requestedQty), 0)
        FROM ReturnCaseItem i
        JOIN i.returnCase r
        WHERE i.orderItemId = :orderItemId
    """)
    BigDecimal sumReturnedQtyByOrderItemId(@Param("orderItemId") UUID orderItemId);

    @Query("""
        SELECT COALESCE(SUM(i.requestedQty), 0)
        FROM ReturnCaseItem i
        JOIN i.returnCase r
        WHERE r.orderId = :orderId
    """)
    BigDecimal sumReturnedQtyByOrderId(@Param("orderId") UUID orderId);
    @Query("SELECT COALESCE(SUM(i.receivedQty), 0) FROM ReturnCaseItem i WHERE i.returnCase.orderId = :orderId")
    BigDecimal sumReceivedQtyByOrderId(@Param("orderId") UUID orderId);

    @Query("SELECT COALESCE(SUM(i.receivedQty), 0) FROM ReturnCaseItem i WHERE i.orderItemId = :orderItemId")
    BigDecimal sumReceivedQtyByOrderItemId(@Param("orderItemId") UUID orderItemId);

}
