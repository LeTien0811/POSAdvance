package com.posadvance.platform.common.context;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

/**
 * Kiểm chứng accessor và phép thu hẹp Store của CurrentActorContext.
 * Chỉ là test source, chưa chạy (NOT_RUN) vì chưa có phép thực thi.
 */
class CurrentActorContextTest {

    private final CurrentActorContext merchantActor = new CurrentActorContext(
            "MERCHANT", "subject-1", "membership-1", "merchant-1", "MERCHANT_STAFF",
            MembershipDomain.MERCHANT, "store-1", "store-assignment-1", 3L, 5L,
            "merchant-assignment-1", 2L, "issuer-1", "ACTIVE", "binding-1", 7L,
            "group-1", "working-1", "role-1");

    @Test
    void keycloakUserIdIsTheVerifiedSubject() {
        assertEquals("subject-1", merchantActor.keycloakUserId());
        assertEquals(merchantActor.subject(), merchantActor.keycloakUserId());
    }

    @Test
    void withStoreNullNarrowsScopeAndKeepsIdentity() {
        CurrentActorContext narrowed = merchantActor.withStore(null);

        assertNull(narrowed.storeId());
        assertNull(narrowed.storeAssignmentId());
        assertNull(narrowed.StoreAssignmentVersion());
        assertEquals("subject-1", narrowed.keycloakUserId());
        assertEquals("membership-1", narrowed.membershipId());
        assertEquals("merchant-1", narrowed.merchantId());
        assertEquals("merchant-assignment-1", narrowed.merchantAssignmentId());
        assertEquals("group-1", narrowed.groupId());
        assertEquals("working-1", narrowed.workingId());
        assertEquals("role-1", narrowed.roleId());
        assertEquals("binding-1", narrowed.bindingId());
    }

    @Test
    void withStoreSameStoreKeepsActor() {
        assertSame(merchantActor, merchantActor.withStore("store-1"));
    }

    @Test
    void withStoreOtherStoreRequiresRevalidation() {
        assertThrows(IllegalStateException.class, () -> merchantActor.withStore("store-foreign"));
    }

    @Test
    void minimalSelectorConstructorLeavesUnverifiedFieldsEmpty() {
        CurrentActorContext selector = new CurrentActorContext(
                "MERCHANT", "subject-1", "membership-1", "merchant-1", "MERCHANT_STAFF");

        assertEquals("subject-1", selector.keycloakUserId());
        assertNull(selector.storeId());
        assertNull(selector.groupId());
        assertNull(selector.roleId());
    }

    @Test
    void holdSelectorConstructorMapsBindingAndVersions() {
        CurrentActorContext selector = new CurrentActorContext(
                "MERCHANT", "subject-1", "membership-1", "merchant-1", "MERCHANT_STAFF",
                MembershipDomain.MERCHANT, "store-1", "binding-1", 7L, 5L);

        assertEquals("store-1", selector.storeId());
        assertEquals("binding-1", selector.bindingId());
        assertEquals(7L, selector.bindingVersion());
        assertEquals(5L, selector.membershipVersion());
        assertNull(selector.storeAssignmentId());
    }
}
