package com.posadvance.platform.order.internal;
import com.posadvance.platform.group.api.CapabilityOperations;
import com.posadvance.platform.group.api.GroupCapabilityApi.Capability;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import com.posadvance.platform.order.internal.credit.OrderCreditObligationRepository;
import com.posadvance.platform.order.internal.servicequeue.ServiceTaskRepository;
import java.util.List;
import org.springframework.stereotype.Component;
/** CapabilityOperations SALES (DEC-03/BUG-002): Order sở hữu readiness/nghĩa vụ bán hàng.
 *  Không tắt SALES khi còn công nợ mở hoặc việc dịch vụ chưa xong trong Merchant active của Group. */
@Component
public class SalesCapabilityOperations implements CapabilityOperations {
    private final OrderCreditObligationRepository obligations;
    private final ServiceTaskRepository serviceTasks;
    private final OrganizationBranchApi branches;
    public SalesCapabilityOperations(OrderCreditObligationRepository obligations,
            ServiceTaskRepository serviceTasks,OrganizationBranchApi branches){
        this.obligations=obligations;this.serviceTasks=serviceTasks;this.branches=branches;
    }
    @Override public Capability capability(){ return Capability.SALES; }
    @Override public boolean readyUnderLock(String groupId,String merchantId,String storeId){
        // Bán hàng sẵn sàng khi branch Merchant/Store còn active thật (không readiness giả).
        return merchantId!=null&&storeId!=null
            && branches.findActiveMerchantIdsInGroup(groupId).contains(merchantId);
    }
    @Override public boolean canDeactivateUnderLock(String groupId){
        return branches.findActiveMerchantIdsInGroup(groupId).stream().noneMatch(m->
            obligations.existsByMerchantIdAndStatusIn(m,List.of("OPEN","PARTIALLY_SETTLED"))
            || serviceTasks.existsByMerchantIdAndStatusIn(m,
                List.of("QUEUED","IN_PROGRESS","RESCHEDULED","OVERDUE")));
    }
}
