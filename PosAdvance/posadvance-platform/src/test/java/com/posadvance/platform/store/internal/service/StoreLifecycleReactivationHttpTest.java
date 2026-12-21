package com.posadvance.platform.store.internal.service;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.authorization.api.dto.authorization.AuthorizationDecisionDto;
import com.posadvance.platform.authorization.api.workspace.WorkspaceAccessApi;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.common.exception.GlobalExceptionHandler;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.merchant.api.merchant.MerchantStoreAssignmentApi;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import com.posadvance.platform.store.api.dto.StoreAuditApi;
import com.posadvance.platform.store.internal.entity.Store;
import com.posadvance.platform.store.internal.entity.StoreConfiguration;
import com.posadvance.platform.store.internal.entity.StoreRepository;
import com.posadvance.platform.store.internal.repository.StoreConfigurationRepository;
import com.posadvance.platform.store.internal.web.StoreWriteController;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class StoreLifecycleReactivationHttpTest {
    private final MerchantQueryApi merchants = mock(MerchantQueryApi.class);
    private final MerchantStoreAssignmentApi bindings = mock(MerchantStoreAssignmentApi.class);
    private final WorkspaceAccessApi operationalAccess = mock(WorkspaceAccessApi.class);
    private final StoreRepository stores = mock(StoreRepository.class);
    private final StoreConfigurationRepository configs = mock(StoreConfigurationRepository.class);
    private final AuthorizationApi authorization = mock(AuthorizationApi.class);
    private final CurrentActorContextProvider actors = mock(CurrentActorContextProvider.class);
    private final OrganizationBranchApi branches = mock(OrganizationBranchApi.class);
    private final StoreAuditApi audit = mock(StoreAuditApi.class);
    private MockMvc http;
    private final CurrentActorContext actor = new CurrentActorContext("GROUP", "subject", "member", "merchant",
            "GROUP_OWNER", MembershipDomain.GROUP, null, null, null, null, null, null,
            "https://fixture.invalid", "ACTIVE", null, null, "group", "working", "role");

    @BeforeEach
    void setup() {
        var service = new StoreWriteApiImpl(merchants, bindings, operationalAccess, stores, configs, audit,
                mock(EntityManager.class), null, actors, authorization, branches);
        http = MockMvcBuilders.standaloneSetup(new StoreWriteController(actors, service, authorization))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        when(actors.current()).thenReturn(actor);
        when(branches.findActiveMerchantBranch("merchant"))
                .thenReturn(Optional.of(new OrganizationBranchApi.Branch("group", "merchant", null)));
        when(authorization.lockAndAuthorize("STORE_LIFECYCLE_MANAGEMENT", null, "subject"))
                .thenReturn(AuthorizationDecisionDto.permit("merchant", "member", "GROUP_OWNER"));
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(
                Jwt.withTokenValue("fixture").header("alg", "RS256").issuer("https://fixture.invalid")
                        .subject("subject").build(), List.of()));
    }

    @AfterEach
    void cleanup() { SecurityContextHolder.clearContext(); }

    @Test
    void realPatchReactivatesInactiveBoundStoreAndAudits() throws Exception {
        store("INACTIVE");
        request("store", "ACTIVE", "MERCHANT", "merchant").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("ACTIVE"));
        verify(audit).append(argThat(entry -> "INACTIVE".equals(entry.getBeforeData().get("status"))
                && "ACTIVE".equals(entry.getAfterData().get("status"))
                && "member".equals(entry.getActorMembershipId())));
        verifyNoInteractions(operationalAccess);
    }

    @Test
    void blocksMissingGrantForeignStoreOtherMerchantAndSuspendedParent() throws Exception {
        when(authorization.lockAndAuthorize("STORE_LIFECYCLE_MANAGEMENT", null, "subject"))
                .thenReturn(AuthorizationDecisionDto.deny("PERMISSION_DENIED"));
        request("store", "ACTIVE", "MERCHANT", "merchant").andExpect(status().isForbidden());
        when(authorization.lockAndAuthorize("STORE_LIFECYCLE_MANAGEMENT", null, "subject"))
                .thenReturn(AuthorizationDecisionDto.permit("merchant", "member", "GROUP_OWNER"));
        when(bindings.findActiveAssignmentByStoreId("foreign"))
                .thenReturn(Optional.of(new MerchantStoreAssignmentApi.Binding("foreign-binding", "sibling", "foreign", 1)));
        request("foreign", "ACTIVE", "MERCHANT", "merchant").andExpect(status().isForbidden());
        when(branches.findActiveMerchantBranch("sibling"))
                .thenReturn(Optional.of(new OrganizationBranchApi.Branch("group", "sibling", null)));
        request("store", "ACTIVE", "MERCHANT", "sibling").andExpect(status().isForbidden());
        when(branches.findActiveMerchantBranch("merchant")).thenReturn(Optional.empty());
        request("store", "ACTIVE", "MERCHANT", "merchant").andExpect(status().isForbidden());
        verifyNoInteractions(stores, audit);
    }

    @Test
    void closedIsTerminalAndStoreTabUsesOldFence() throws Exception {
        store("CLOSED");
        request("store", "ACTIVE", "MERCHANT", "merchant").andExpect(status().isConflict());
        request("store", "ACTIVE", "STORE", "store").andExpect(status().isForbidden());
        verify(authorization).author("STORE_LIFECYCLE_MANAGEMENT", "STORE", null, "store", "subject");
        verifyNoInteractions(audit);
    }

    @Test
    void suspensionKeepsOldAuthorizationAndOperationalFence() throws Exception {
        store("ACTIVE");
        when(authorization.author("STORE_LIFECYCLE_MANAGEMENT", "STORE", null, "store", "subject"))
                .thenReturn(AuthorizationDecisionDto.permit("merchant", "member", "GROUP_OWNER"));
        when(operationalAccess.lockWrite("STORE_LIFECYCLE_MANAGEMENT", "merchant", "member", "store"))
                .thenReturn(actor);
        request("store", "INACTIVE", "MERCHANT", "merchant").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("INACTIVE"));
        verify(operationalAccess).lockWrite("STORE_LIFECYCLE_MANAGEMENT", "merchant", "member", "store");
        verify(authorization, never()).lockAndAuthorize(anyString(), any(), anyString());
    }

    private void store(String status) {
        var binding = new MerchantStoreAssignmentApi.Binding("binding", "merchant", "store", 1);
        when(bindings.findActiveAssignmentByStoreId("store")).thenReturn(Optional.of(binding));
        when(bindings.lockActiveBinding("merchant", "store")).thenReturn(binding);
        when(stores.lockById("store")).thenReturn(Optional.of(
                Store.builder().storeId("store").status(status).storeVersion(1L).build()));
        when(configs.lockLatestByStoreId("store")).thenReturn(Optional.of(StoreConfiguration.builder().build()));
    }

    private org.springframework.test.web.servlet.ResultActions request(String id, String status, String type, String ctx)
            throws Exception {
        return http.perform(patch("/api/v1/stores/{storeId}/status", id)
                .header("X-Context-Type", type).header("X-Context-Id", ctx)
                .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"" + status + "\"}"));
    }
}
