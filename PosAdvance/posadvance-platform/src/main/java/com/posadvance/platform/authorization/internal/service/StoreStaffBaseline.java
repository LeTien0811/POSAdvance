package com.posadvance.platform.authorization.internal.service;

import com.posadvance.platform.authorization.api.permission.PermissionScope;
import com.posadvance.platform.authorization.internal.entity.Permissions;
import com.posadvance.platform.authorization.internal.enums.RoleStatus;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.membership.api.working.WorkingContextView;
import java.util.Set;

public final class StoreStaffBaseline {
    public static final Set<String> ACTIONS = Set.of("ORDER_CREATE", "ORDER_READ_OWN", "POS_OPERATION", "PRICE_CATALOG", "ORDER_PAYMENT_CONFIRM_OWN");

    private StoreStaffBaseline() {}

    static boolean eligible(CurrentActorContext actor, WorkingContextView work, String storeId) {
        return actor.membershipDomain() != null && storeId != null && storeId.equals(actor.storeId())
                && "STORE".equals(work.scope()) && storeId.equals(work.workingSpaceId())
                && "STAFF".equals(work.memberType()) && "WORKING".equals(work.status())
                && work.workingId().equals(actor.workingId()) && work.memberId().equals(actor.membershipId());
    }

    static boolean configured(Permissions permission) {
        return permission.getStatus() == RoleStatus.ACTIVE
                && ACTIONS.contains(permission.getCode())
                && (permission.getPermissionScope() == PermissionScope.STORE
                    || ("PRICE_CATALOG".equals(permission.getCode())
                        && permission.getPermissionScope() == PermissionScope.MERCHANT));
    }
}
