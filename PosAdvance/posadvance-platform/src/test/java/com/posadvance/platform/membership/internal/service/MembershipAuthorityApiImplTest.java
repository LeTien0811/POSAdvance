package com.posadvance.platform.membership.internal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.membership.api.MemberContextApi;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/**
 * Kiểm chứng MembershipAuthorityApiImpl: chỉ trả actor khi selector của
 * Cart/Inventory Hold khớp actor thẩm quyền phân giải lại từ JWT và
 * WorkingContext; lệch identity, tenant, binding hoặc version đều từ chối
 * fail-closed. Chỉ là test source, chưa chạy (NOT_RUN).
 */
class MembershipAuthorityApiImplTest {

    private final MemberContextApi memberContext = mock(MemberContextApi.class);
    private final MembershipAuthorityApiImpl authority =
            new MembershipAuthorityApiImpl(memberContext);

    /** Selector đúng shape CartAccess/InventoryHoldService dựng. */
    private CurrentActorContext selector(String subject, String merchantId, String storeId,
            String bindingId, Long bindingVersion, Long membershipVersion) {
        return new CurrentActorContext("MERCHANT", subject, "membership-1", merchantId,
                "MERCHANT_STAFF", MembershipDomain.MERCHANT, storeId,
                bindingId, bindingVersion, membershipVersion);
    }

    /** Actor thẩm quyền MemberContextApi trả sau khi xác minh JWT/WorkingContext. */
    private CurrentActorContext authoritativeActor() {
        return new CurrentActorContext("MERCHANT", "user-1", "membership-1", "merchant-1",
                "MERCHANT_STAFF", MembershipDomain.MERCHANT, "store-1",
                null, null, 3L, null, null, "https://issuer.example", "ACTIVE",
                "binding-1", 2L, null, "working-1", "role-1");
    }

    private void stubAuthoritativeResolution() {
        when(memberContext.initMemberContext(
                MembershipDomain.MERCHANT, "merchant-1", "store-1"))
                .thenReturn(authoritativeActor());
    }

    @Test
    void matchingSelectorReturnsAuthoritativeActor() {
        stubAuthoritativeResolution();
        var selected = selector("user-1", "merchant-1", "store-1", "binding-1", 2L, 3L);

        assertEquals(authoritativeActor(), authority.resolve(selected).actor());
    }

    @Test
    void merchantScopeSelectorWithoutBindingMayTargetStoreInBranch() {
        stubAuthoritativeResolution();
        var selected = selector("user-1", "merchant-1", "store-1", null, null, 3L);

        assertEquals("store-1", authority.resolve(selected).actor().storeId());
    }

    @Test
    void selectorClaimingAnotherIdentityIsDenied() {
        stubAuthoritativeResolution();
        var selected = selector("user-2", "merchant-1", "store-1", null, null, 3L);

        var exception = assertThrows(BusinessException.class, () -> authority.resolve(selected));
        assertEquals(HttpStatus.FORBIDDEN, exception.getStatus());
    }

    @Test
    void staleBindingEvidenceFromAnotherStoreIsDenied() {
        stubAuthoritativeResolution();
        var selected = selector("user-1", "merchant-1", "store-1", "binding-other", 1L, 3L);

        assertThrows(BusinessException.class, () -> authority.resolve(selected));
    }

    @Test
    void changedMembershipVersionIsDenied() {
        stubAuthoritativeResolution();
        var selected = selector("user-1", "merchant-1", "store-1", "binding-1", 2L, 2L);

        assertThrows(BusinessException.class, () -> authority.resolve(selected));
    }

    @Test
    void incompleteSelectorIsDeniedWithoutQueryingAuthority() {
        var selected = selector("user-1", "merchant-1", null, null, null, null);

        assertThrows(BusinessException.class, () -> authority.resolve(selected));
        verifyNoInteractions(memberContext);
    }

    @Test
    void crossTenantTargetDeniedByMemberContextPropagates() {
        when(memberContext.initMemberContext(
                MembershipDomain.MERCHANT, "merchant-2", "store-9"))
                .thenThrow(new BusinessException("USER_CONTEXT_NOT_FOUND", HttpStatus.FORBIDDEN));
        var selected = selector("user-1", "merchant-2", "store-9", null, null, 3L);

        assertThrows(BusinessException.class, () -> authority.resolve(selected));
    }
}
