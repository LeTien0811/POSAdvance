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
    @Override
    public java.util.Set<ReadinessScope> readinessScopes() {
        return java.util.Set.of(ReadinessScope.GROUP, ReadinessScope.MERCHANT, ReadinessScope.STORE);
    }

    @Override
    public boolean readyUnderLock(String groupId, String merchantId, String storeId) {
        if (groupId == null || groupId.isBlank()) return false;
        if (storeId != null && !storeId.isBlank()) {
            // Dùng nhánh của đúng Store đang thiết lập khi caller truyền storeId cụ thể.
            return branches.findActiveStoreBranch(storeId)
                    .filter(branch -> groupId.equals(branch.groupId())
                            && (merchantId == null || merchantId.isBlank() || merchantId.equals(branch.merchantId())))
                    .isPresent();
        }
        if (merchantId != null && !merchantId.isBlank()) {
            return branches.findActiveMerchantBranch(merchantId)
                    .filter(branch -> groupId.equals(branch.groupId()))
                    .isPresent()
                    && !branches.findActiveStoreIdsInMerchant(merchantId).isEmpty();
        }
        // Ở phạm vi quản trị Hệ thống kinh doanh (Group Workspace): sẵn sàng nếu có ít nhất 1 Đơn vị kinh doanh
        // và Điểm kinh doanh đang ACTIVE thuộc Group.
        return branches.findActiveMerchantIdsInGroup(groupId).stream()
                .anyMatch(mId -> !branches.findActiveStoreIdsInMerchant(mId).isEmpty());
    }

    @Override public boolean canDeactivateUnderLock(String groupId){
        return branches.findActiveMerchantIdsInGroup(groupId).stream().noneMatch(m->
            obligations.existsByMerchantIdAndStatusIn(m,List.of("OPEN","PARTIALLY_SETTLED"))
            || serviceTasks.existsByMerchantIdAndStatusIn(m,
                List.of("QUEUED","IN_PROGRESS","RESCHEDULED","OVERDUE")));
    }
}
