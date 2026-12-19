package com.posadvance.platform.authorization.internal.service;

import com.posadvance.platform.authorization.api.permission.PermissionScope;
import com.posadvance.platform.common.enums.MembershipScope;
import com.posadvance.platform.common.enums.RoleScope;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Stream G QA — ma trận grant/redelegate của RbacPolicy (REVIEW-03..05).
 * Bổ sung cho RbacScopeDelegationTest: quét toàn bộ tổ hợp
 * classification x actor x scope thay vì vài trường hợp rời.
 * Trạng thái: NOT_RUN (chưa chạy trong môi trường agent).
 */
class RbacGrantMatrixRegressionTest {

    private final RbacPolicy policy = new RbacPolicy();

    private boolean grant(boolean canManage, boolean owner, String classification) {
        return policy.canGrantPermission(canManage, owner, MembershipScope.MERCHANT,
                RoleScope.MERCHANT, PermissionScope.MERCHANT, null, classification);
    }

    @Test
    void grantMatrixByClassificationAndActor() {
        // REDELEGABLE: quản lý Role cấp được, Owner cũng cấp được.
        assertTrue(grant(true, false, RbacPolicy.REDELEGABLE));
        assertTrue(grant(true, true, RbacPolicy.REDELEGABLE));
        // PROTECTED: chỉ Owner đã xác minh.
        assertFalse(grant(true, false, RbacPolicy.PROTECTED));
        assertTrue(grant(true, true, RbacPolicy.PROTECTED));
        // SERVICE_ONLY/SYSTEM_ONLY/null: không ai cấp mới, kể cả Owner.
        for (String c : new String[]{RbacPolicy.SERVICE_ONLY, RbacPolicy.SYSTEM_ONLY, null, "UNKNOWN"}) {
            assertFalse(grant(true, true, c), "classification=" + c);
            assertFalse(grant(true, false, c), "classification=" + c);
        }
        // Không có ROLE_MANAGEMENT: chặn mọi classification.
        for (String c : new String[]{RbacPolicy.REDELEGABLE, RbacPolicy.PROTECTED}) {
            assertFalse(grant(false, true, c), "classification=" + c);
        }
    }

    @Test
    void delegableColumnNeverOverridesClassification() {
        // Cột delegable legacy true/false/null không đổi kết quả grant.
        for (Boolean delegable : new Boolean[]{true, false, null}) {
            assertFalse(policy.canGrantPermission(true, true, MembershipScope.MERCHANT,
                    RoleScope.MERCHANT, PermissionScope.MERCHANT, delegable, null));
            assertTrue(policy.canGrantPermission(true, false, MembershipScope.MERCHANT,
                    RoleScope.MERCHANT, PermissionScope.MERCHANT, delegable, RbacPolicy.REDELEGABLE));
            assertFalse(policy.isRedelegable(RbacPolicy.PROTECTED, delegable, PermissionScope.MERCHANT));
            assertTrue(policy.isRedelegable(RbacPolicy.REDELEGABLE, delegable, PermissionScope.MERCHANT));
        }
    }

    @Test
    void systemAndNullScopeAlwaysDenied() {
        for (PermissionScope scope : new PermissionScope[]{PermissionScope.SYSTEM, null}) {
            assertFalse(policy.canGrantPermission(true, true, MembershipScope.MERCHANT,
                    RoleScope.MERCHANT, scope, true, RbacPolicy.REDELEGABLE));
            assertFalse(policy.isRedelegable(RbacPolicy.REDELEGABLE, true, scope));
            assertFalse(policy.isClassifiedBusinessScope(scope));
        }
    }

    @Test
    void storeActorCannotGrantMerchantScopePermission() {
        // Actor STORE không cấp quyền scope MERCHANT cho Role STORE/MERCHANT.
        assertFalse(policy.canGrantPermission(true, false, MembershipScope.STORE,
                RoleScope.STORE, PermissionScope.MERCHANT, true, RbacPolicy.REDELEGABLE));
        assertFalse(policy.canGrantPermission(true, true, MembershipScope.STORE,
                RoleScope.MERCHANT, PermissionScope.MERCHANT, true, RbacPolicy.PROTECTED));
        // Actor STORE cấp quyền STORE cho Role STORE thì được (REDELEGABLE).
        assertTrue(policy.canGrantPermission(true, false, MembershipScope.STORE,
                RoleScope.STORE, PermissionScope.STORE, true, RbacPolicy.REDELEGABLE));
    }

    @Test
    void grantableForActorMirrorsGrantMatrix() {
        assertTrue(policy.isGrantableForActor(RbacPolicy.REDELEGABLE, null, PermissionScope.STORE, false));
        assertFalse(policy.isGrantableForActor(RbacPolicy.PROTECTED, null, PermissionScope.STORE, false));
        assertTrue(policy.isGrantableForActor(RbacPolicy.PROTECTED, null, PermissionScope.STORE, true));
        assertFalse(policy.isGrantableForActor(null, true, PermissionScope.STORE, true));
        assertFalse(policy.isGrantableForActor(RbacPolicy.SERVICE_ONLY, true, PermissionScope.STORE, true));
    }

    @Test
    void eligibleScopesNeverIncludeSystem() {
        for (MembershipScope actor : MembershipScope.values()) {
            for (RoleScope target : RoleScope.values()) {
                assertFalse(policy.eligiblePermissionScopes(actor, target)
                        .contains(PermissionScope.SYSTEM), actor + "->" + target);
            }
        }
        assertEquals(java.util.List.of(PermissionScope.STORE, PermissionScope.BUSINESS),
                policy.eligiblePermissionScopes(MembershipScope.MERCHANT, RoleScope.STORE));
    }
}
