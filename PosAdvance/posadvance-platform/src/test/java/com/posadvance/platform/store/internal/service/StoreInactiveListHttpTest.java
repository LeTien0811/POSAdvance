package com.posadvance.platform.store.internal.service;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.authorization.api.dto.authorization.AuthorizationDecisionDto;
import com.posadvance.platform.authorization.api.workspace.WorkspaceAccessApi;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.common.exception.GlobalExceptionHandler;
import com.posadvance.platform.common.web.StablePageResponseAdvice;
import com.posadvance.platform.merchant.api.merchant.MerchantStoreAssignmentApi;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import com.posadvance.platform.store.api.StoreQueryApi;
import com.posadvance.platform.store.api.dto.StoreSearchRequest;
import com.posadvance.platform.store.api.dto.StoreStatus;
import com.posadvance.platform.store.internal.web.StoreQueryController;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class StoreInactiveListHttpTest {
    private final CurrentActorContextProvider actors = mock(CurrentActorContextProvider.class);
    private final WorkspaceAccessApi operational = mock(WorkspaceAccessApi.class);
    private final StoreQueryApi stores = mock(StoreQueryApi.class);
    private final AuthorizationApi authorization = mock(AuthorizationApi.class);
    private final OrganizationBranchApi branches = mock(OrganizationBranchApi.class);
    private final MerchantStoreAssignmentApi bindings = mock(MerchantStoreAssignmentApi.class);
    private MockMvc http;

    @BeforeEach
    void setup() {
        http = MockMvcBuilders.standaloneSetup(
                new StoreQueryController(actors, operational, stores, authorization, branches, bindings))
                .setControllerAdvice(new GlobalExceptionHandler(), new StablePageResponseAdvice()).build();
        when(actors.current()).thenReturn(new CurrentActorContext("GROUP", "subject", "member", "merchant",
                "GROUP_OWNER", MembershipDomain.GROUP, null, null, null, null, null, null,
                "https://fixture.invalid", "ACTIVE", null, null, "group", "working", "role"));
        when(branches.findActiveMerchantBranch("merchant"))
                .thenReturn(Optional.of(new OrganizationBranchApi.Branch("group", "merchant", null)));
        when(stores.searchInStores(anyCollection(), any(), any())).thenAnswer(invocation -> Page.empty(invocation.getArgument(2)));
        when(operational.visibleStoreIds(any())).thenReturn(List.of("active"));
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(
                Jwt.withTokenValue("fixture").header("alg", "RS256").issuer("https://fixture.invalid")
                        .subject("subject").build(), List.of()));
    }

    @AfterEach
    void cleanup() { SecurityContextHolder.clearContext(); }

    @Test
    void inactiveFilterUsesExactActiveBindingsWithSamePaginationAndSearch() throws Exception {
        when(authorization.author("STORE_LIFECYCLE_MANAGEMENT", "MERCHANT", "merchant", null, "subject"))
                .thenReturn(AuthorizationDecisionDto.permit("merchant", "member", "GROUP_OWNER"));
        when(bindings.findActiveAssignmentsForMerchant("merchant"))
                .thenReturn(List.of(new MerchantStoreAssignmentApi.Binding("binding", "merchant", "inactive", 1)));
        http.perform(get("/api/v1/stores").param("status", "INACTIVE").param("search", "fixture")
                .param("page", "2").param("size", "500")
                .header("X-Context-Type", "MERCHANT").header("X-Context-Id", "merchant"))
                .andExpect(status().isOk());
        verify(stores).searchInStores(List.of("inactive"), new StoreSearchRequest("fixture", StoreStatus.INACTIVE, null, true),
                PageRequest.of(2, 100, Sort.by("storeName")));
        verifyNoInteractions(operational);
    }

    @Test
    void explicitManagementListsBothStatesWithClosedExcludedBySearchSpec() throws Exception {
        when(authorization.author("STORE_LIFECYCLE_MANAGEMENT", "MERCHANT", "merchant", null, "subject"))
                .thenReturn(AuthorizationDecisionDto.permit("merchant", "member", "GROUP_OWNER"));
        when(bindings.findActiveAssignmentsForMerchant("merchant"))
                .thenReturn(List.of(new MerchantStoreAssignmentApi.Binding("binding", "merchant", "bound", 1)));
        http.perform(get("/api/v1/stores").param("includeInactive", "true")
                .header("X-Context-Type", "MERCHANT").header("X-Context-Id", "merchant"))
                .andExpect(status().isOk());
        verify(stores).searchInStores(eq(List.of("bound")),
                eq(new StoreSearchRequest(null, null, null, true)), any());
        verifyNoInteractions(operational);
    }

    @Test
    void directoryOnlyLegacyAndOtherStatusDoNotExpandOperationalVisibility() throws Exception {
        http.perform(get("/api/v1/stores").param("status", "INACTIVE")
                .header("X-Context-Type", "MERCHANT").header("X-Context-Id", "merchant"))
                .andExpect(status().isOk());
        http.perform(get("/api/v1/stores").param("status", "INACTIVE")).andExpect(status().isOk());
        http.perform(get("/api/v1/stores").param("status", "CLOSED")
                .header("X-Context-Type", "MERCHANT").header("X-Context-Id", "merchant"))
                .andExpect(status().isOk());
        http.perform(get("/api/v1/stores")
                .header("X-Context-Type", "MERCHANT").header("X-Context-Id", "merchant"))
                .andExpect(status().isOk());
        verify(stores, times(4)).searchInStores(eq(List.of("active")), any(), any());
        verifyNoInteractions(bindings);
    }

    @Test
    void rejectsAnotherMerchantAndInactiveParentBeforeFetchingBindings() throws Exception {
        when(branches.findActiveMerchantBranch("sibling"))
                .thenReturn(Optional.of(new OrganizationBranchApi.Branch("group", "sibling", null)));
        http.perform(get("/api/v1/stores").param("status", "INACTIVE")
                .header("X-Context-Type", "MERCHANT").header("X-Context-Id", "sibling"))
                .andExpect(status().isForbidden());
        when(branches.findActiveMerchantBranch("merchant")).thenReturn(Optional.empty());
        http.perform(get("/api/v1/stores").param("status", "INACTIVE")
                .header("X-Context-Type", "MERCHANT").header("X-Context-Id", "merchant"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(bindings, stores);
    }
}
