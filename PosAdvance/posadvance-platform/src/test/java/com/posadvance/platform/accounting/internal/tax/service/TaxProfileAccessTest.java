package com.posadvance.platform.accounting.internal.tax.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.authorization.api.dto.authorization.AuthorizationDecisionDto;
import com.posadvance.platform.common.context.*;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.merchant.api.dto.MembershipQueryDto;
import com.posadvance.platform.merchant.api.dto.MerchantSummaryDto;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

class TaxProfileAccessTest {
    private final CurrentActorContextProvider actors = mock(CurrentActorContextProvider.class);
    private final MerchantQueryApi merchants = mock(MerchantQueryApi.class);
    private final AuthorizationApi authorization = mock(AuthorizationApi.class);
    private final TaxProfileAccess access = new TaxProfileAccess(actors, merchants, authorization);

    @BeforeEach void auth() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("user-1", null, List.of()));
        var summary = mock(MerchantSummaryDto.class);
        when(summary.isActive()).thenReturn(true);
        when(merchants.getMerchantSummary("merchant-1")).thenReturn(Optional.of(summary));
        var decision = mock(AuthorizationDecisionDto.class);
        when(decision.allowed()).thenReturn(true);
        when(authorization.checkPermission(anyString(), anyString(), anyString())).thenReturn(decision);
    }
    @AfterEach void clear() { SecurityContextHolder.clearContext(); }

    private CurrentActorContext groupActor() {
        return new CurrentActorContext("GROUP", "user-1", "membership-1", "merchant-1",
                "GROUP_OWNER", MembershipDomain.GROUP, null, null, null, 3L, null, null,
                null, "ACTIVE", null, null, "group-1", "working-1", "role-1");
    }

    @Test void groupOwnerInheritedIntoChildMerchantIsAccepted() {
        when(actors.current()).thenReturn(groupActor());
        when(merchants.findCurrentMembership("user-1", "membership-1", "merchant-1"))
                .thenReturn(Optional.empty());
        when(merchants.findGroupId("merchant-1")).thenReturn(Optional.of("group-1"));
        assertEquals("merchant-1", access.require("TAX_PROFILE_VIEW").merchantId());
    }

    @Test void groupActorOutsideBranchIsDenied() {
        when(actors.current()).thenReturn(groupActor());
        when(merchants.findCurrentMembership(anyString(), anyString(), anyString()))
                .thenReturn(Optional.empty());
        when(merchants.findGroupId("merchant-1")).thenReturn(Optional.of("group-other"));
        assertThrows(BusinessException.class, () -> access.require("TAX_PROFILE_VIEW"));
    }

    @Test void directMerchantMemberStillAccepted() {
        var actor = new CurrentActorContext("MERCHANT", "user-1", "membership-1", "merchant-1", "MERCHANT_OWNER");
        when(actors.current()).thenReturn(actor);
        var membership = mock(MembershipQueryDto.class);
        when(membership.status()).thenReturn("ACTIVE");
        when(membership.merchantId()).thenReturn("merchant-1");
        when(membership.keycloakUserId()).thenReturn("user-1");
        when(membership.membershipType()).thenReturn("MERCHANT_OWNER");
        when(membership.membershipVersion()).thenReturn(2L);
        when(merchants.findCurrentMembership("user-1", "membership-1", "merchant-1"))
                .thenReturn(Optional.of(membership));
        assertEquals("merchant-1", access.require("TAX_PROFILE_VIEW").merchantId());
    }
}
