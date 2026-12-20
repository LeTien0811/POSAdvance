package com.posadvance.platform.order.internal.salesreturn.service;

import com.posadvance.platform.finance.api.query.CashRefundApprovalLookup;
import com.posadvance.platform.order.internal.salesreturn.repository.ReturnCaseRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.*;
import java.util.*;

@Component
@RequiredArgsConstructor
public class CashRefundApprovalAdapter implements CashRefundApprovalLookup {
    private final ReturnCaseRepository cases;
    private com.posadvance.platform.order.internal.salesreturn.repository.ReturnRefundAllocationRepository refundAllocations;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void refundAllocationContract(
            com.posadvance.platform.order.internal.salesreturn.repository.ReturnRefundAllocationRepository refundAllocations) {
        this.refundAllocations = refundAllocations;
    }

    @Override @Transactional(propagation = Propagation.MANDATORY)
    public Optional<Approval> lock(UUID id, String merchant, String store) {
        return cases.findByIdWithLock(id).filter(c -> merchant.equals(c.getMerchantId()) && store.equals(c.getStoreId()) && c.isRefundRequested() && c.getApprovedAt()!=null && c.getApprovedBy()!=null && !c.getApprovedBy().isBlank())
                .map(c -> new Approval(c.getId(),c.getOrderId().toString(),c.getMerchantId(),c.getStoreId(),c.getApprovedRefundAmount(),c.getActualRefundedAmount(),c.getRefundStatus().name(), cashRefundAmount(c.getId())));
    }

    /** Tong phan hoan tien mat theo ke hoach phan bo 6A-5b; null neu case cu chua co ke hoach. */
    private java.math.BigDecimal cashRefundAmount(UUID caseId) {
        if (refundAllocations == null) return null;
        var rows = refundAllocations.findByReturnCaseIdOrderBySequenceNoAsc(caseId);
        if (rows.isEmpty()) return null;
        return rows.stream().filter(r -> "CASH".equals(r.getRefundMethod()))
                .map(r -> r.getAmount()).reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add);
    }
}
