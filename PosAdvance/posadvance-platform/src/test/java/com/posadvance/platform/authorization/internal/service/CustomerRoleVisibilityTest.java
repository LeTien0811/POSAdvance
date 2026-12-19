package com.posadvance.platform.authorization.internal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.posadvance.platform.authorization.internal.entity.BusinessRoles;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class CustomerRoleVisibilityTest {

    // Merchant m1 thuộc Group g1; Merchant m2 độc lập.
    private final OrganizationBranchApi branches = new OrganizationBranchApi() {
        @Override
        public Optional<Branch> findActiveMerchantBranch(String merchantId) {
            return Optional.of(new Branch("m1".equals(merchantId) ? "g1" : null, merchantId, null));
        }

        @Override
        public Optional<Branch> findActiveStoreBranch(String storeId) {
            return Optional.of(new Branch("g1", "m1", storeId));
        }

        @Override
        public List<String> findActiveMerchantIdsInGroup(String groupId) {
            return List.of("m1");
        }
    };

    private final CustomerRoleVisibility visibility = new CustomerRoleVisibility(branches);

    private CurrentActorContext actor(String scope, String merchantId, String storeId, String groupId) {
        return actor(scope, merchantId, storeId, groupId, "STAFF");
    }

    private CurrentActorContext actor(String scope, String merchantId, String storeId, String groupId,
            String membershipType) {
        return new CurrentActorContext(scope, "subject", "member", merchantId, membershipType,
                null, storeId, null, null, null, null, null, null, null, null, null,
                groupId, null, null);
    }

    private BusinessRoles role(String scope, boolean initial, String ownerScope, String ownerId,
            String createdScope, String createdSpaceId) {
        return BusinessRoles.builder().roleId("r1").code("CODE").name("Role").description("d")
                .roleScope(scope).initialRole(initial).ownerScope(ownerScope).ownerId(ownerId)
                .createdScope(createdScope).createdSpaceId(createdSpaceId)
                .status("ACTIVE").version(0L).build();
    }

    @Test
    void groupContextSeesTemplatesAndGroupPoolAllScopes() {
        var context = visibility.resolve(actor("GROUP", null, null, "g1"));
        assertTrue(visibility.isVisible(context, role("GROUP", true, "SYSTEM", null, null, null)));
        assertTrue(visibility.isVisible(context, role("STORE", false, "GROUP", "g1", "STORE", "s1")));
        assertFalse(visibility.isVisible(context, role("STORE", false, "GROUP", "g2", "STORE", "s1")));
        assertFalse(visibility.isVisible(context, role("MERCHANT", false, "MERCHANT", "m1", null, null)));
    }

    @Test
    void merchantInGroupSeesGroupPoolMerchantStoreOnly() {
        var context = visibility.resolve(actor("MERCHANT", "m1", null, null));
        assertTrue(visibility.isVisible(context, role("MERCHANT", true, "SYSTEM", null, null, null)));
        assertTrue(visibility.isVisible(context, role("STORE", false, "GROUP", "g1", "GROUP", "g1")));
        // Role GROUP và pool Merchant cũ không hiện ở context Merchant thuộc Group.
        assertFalse(visibility.isVisible(context, role("GROUP", true, "SYSTEM", null, null, null)));
        assertFalse(visibility.isVisible(context, role("MERCHANT", false, "MERCHANT", "m1", null, null)));
    }

    @Test
    void independentMerchantAndStoreContexts() {
        var merchant = visibility.resolve(actor("MERCHANT", "m2", null, null));
        assertTrue(visibility.isVisible(merchant, role("STORE", false, "MERCHANT", "m2", "STORE", "s9")));
        assertFalse(visibility.isVisible(merchant, role("STORE", false, "GROUP", "g1", null, null)));

        var store = visibility.resolve(actor("STORE", "m1", "s1", null));
        assertTrue(visibility.isVisible(store, role("STORE", true, "SYSTEM", null, null, null)));
        assertFalse(visibility.isVisible(store, role("MERCHANT", false, "GROUP", "g1", null, null)));
    }

    @Test
    void systemOwnedNonInitialRoleIsNeverCustomerVisible() {
        var context = visibility.resolve(actor("GROUP", null, null, "g1"));
        BusinessRoles systemAdmin = role("SYSTEM", false, "SYSTEM", null, null, null);
        assertFalse(visibility.isVisible(context, systemAdmin));
        assertEquals(CustomerRoleVisibility.SOURCE_ORGANIZATION, visibility.sourceKind(systemAdmin));
        assertEquals(CustomerRoleVisibility.SOURCE_SYSTEM_TEMPLATE,
                visibility.sourceKind(role("STORE", true, "SYSTEM", null, null, null)));
    }

    @Test
    void invisibleRoleIs404LikeNonexistent() {
        var context = visibility.resolve(actor("STORE", "m1", "s1", null));
        BusinessException ex = assertThrows(BusinessException.class,
                () -> visibility.requireVisible(context,
                        role("STORE", false, "GROUP", "g2", null, null)));
        assertEquals(HttpStatus.NOT_FOUND, ex.getStatus());
        assertEquals("ROLE_NOT_FOUND", ex.getMessage());
        assertThrows(BusinessException.class, () -> visibility.requireVisible(context, null));
    }

    @Test
    void stewardshipFailClosedBelowPoolOwner() {
        var merchant = visibility.resolve(actor("MERCHANT", "m1", null, null));
        assertTrue(visibility.hasStewardship(merchant,
                role("STORE", false, "GROUP", "g1", "MERCHANT", "m1")));
        assertFalse(visibility.hasStewardship(merchant,
                role("STORE", false, "GROUP", "g1", "GROUP", "g1")));
        assertFalse(visibility.hasStewardship(merchant,
                role("STORE", false, "GROUP", "g1", null, null)));

        var store = visibility.resolve(actor("STORE", "m1", "s1", null));
        assertTrue(visibility.hasStewardship(store,
                role("STORE", false, "GROUP", "g1", "STORE", "s1")));
        assertFalse(visibility.hasStewardship(store,
                role("STORE", false, "GROUP", "g1", "STORE", "s2")));

        var group = visibility.resolve(actor("GROUP", null, null, "g1"));
        assertTrue(visibility.hasStewardship(group,
                role("STORE", false, "GROUP", "g1", "STORE", "s2")));
        assertFalse(visibility.hasStewardship(group,
                role("STORE", true, "SYSTEM", null, null, null)));
    }

    @Test
    void verifiedOwnerMustMatchTargetOrganization() {
        var groupOwner = actor("GROUP", null, null, "g1", "GROUP_OWNER");
        assertTrue(visibility.isVerifiedOwner(groupOwner, "g1", "m1"));
        assertFalse(visibility.isVerifiedOwner(groupOwner, "g2", "m1"));

        var merchantOwner = actor("MERCHANT", "m1", null, null, "MERCHANT_OWNER");
        assertTrue(visibility.isVerifiedOwner(merchantOwner, "g1", "m1"));
        assertFalse(visibility.isVerifiedOwner(merchantOwner, "g1", "m2"));
        assertFalse(visibility.isVerifiedOwner(merchantOwner, "g1", null));

        // Owner Merchant đang ở context Store của chính Merchant vẫn là
        // Owner đúng tổ chức; nhân viên Store tự phong thì không.
        var ownerInStore = actor("STORE", "m1", "s1", null, "MERCHANT_OWNER");
        assertTrue(visibility.isVerifiedOwner(ownerInStore, "g1", "m1"));
        var staff = actor("STORE", "m1", "s1", null, "STAFF");
        assertFalse(visibility.isVerifiedOwner(staff, "g1", "m1"));
    }

    @Test
    void grantDisabledReasonMatrix() {
        RbacPolicy policy = new RbacPolicy();
        var scope = com.posadvance.platform.authorization.api.permission.PermissionScope.STORE;
        assertEquals(null, policy.grantDisabledReason("REDELEGABLE", scope, true, false, null, false));
        assertEquals("PERMISSION_PROTECTED_OWNER_ONLY",
                policy.grantDisabledReason("PROTECTED", scope, true, false, null, false));
        assertEquals(null, policy.grantDisabledReason("PROTECTED", scope, true, true, null, false));
        assertEquals("PERMISSION_NOT_CLASSIFIED",
                policy.grantDisabledReason(null, scope, true, true, null, false));
        assertEquals("PERMISSION_SERVICE_ONLY",
                policy.grantDisabledReason("SERVICE_ONLY", scope, true, true, null, false));
        assertEquals("CAPABILITY_NOT_SELECTED:SALES",
                policy.grantDisabledReason("REDELEGABLE", scope, true, false, "SALES", false));
        assertEquals(null,
                policy.grantDisabledReason("REDELEGABLE", scope, true, false, "SALES", true));
        assertEquals("PERMISSION_INACTIVE",
                policy.grantDisabledReason("REDELEGABLE", scope, false, false, null, false));
    }
}
