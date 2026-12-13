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
    @Override @Transactional(propagation = Propagation.MANDATORY)
    public Optional<Approval> lock(UUID id, String merchant, String store) {
        return cases.findByIdWithLock(id).filter(c -> merchant.equals(c.getMerchantId()) && store.equals(c.getStoreId()) && c.isRefundRequested() && c.getApprovedAt()!=null && c.getApprovedBy()!=null && !c.getApprovedBy().isBlank())
                .map(c -> new Approval(c.getId(),c.getOrderId().toString(),c.getMerchantId(),c.getStoreId(),c.getApprovedRefundAmount(),c.getActualRefundedAmount(),c.getRefundStatus().name()));
    }
}
