package com.posadvance.platform.order.internal.salesreturn.repository;

import com.posadvance.platform.order.internal.salesreturn.entity.ReturnRefundAllocation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface ReturnRefundAllocationRepository extends JpaRepository<ReturnRefundAllocation, UUID> {

    List<ReturnRefundAllocation> findByReturnCaseIdOrderBySequenceNoAsc(UUID returnCaseId);

    /** Phan bo hoan cua cac case khac cung don: tran tich luy theo phan goc. */
    @Query("SELECT a FROM ReturnRefundAllocation a, ReturnCase c "
            + "WHERE c.id = a.returnCaseId AND c.orderId = :orderId AND a.returnCaseId <> :caseId")
    List<ReturnRefundAllocation> findPriorByOrderId(@Param("orderId") UUID orderId,
                                                    @Param("caseId") UUID caseId);
}
