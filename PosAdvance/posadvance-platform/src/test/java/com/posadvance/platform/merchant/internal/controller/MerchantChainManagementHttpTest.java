package com.posadvance.platform.merchant.internal.controller;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.authorization.api.dto.authorization.AuthorizationDecisionDto;
import com.posadvance.platform.authorization.api.workspace.WorkspaceAccessApi;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.common.exception.GlobalExceptionHandler;
import com.posadvance.platform.group.api.GroupQueryApi;
import com.posadvance.platform.group.api.GroupSummary;
import com.posadvance.platform.merchant.api.dto.MerchantStatus;
import com.posadvance.platform.merchant.api.dto.MerchantSummaryDto;
import com.posadvance.platform.merchant.api.merchant.MerchantOutboxApi;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.merchant.api.merchant.MerchantWriteApi;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import com.posadvance.platform.merchant.internal.entity.Merchant;
import com.posadvance.platform.merchant.internal.repository.MerchantGroupAssignmentRepository;
import com.posadvance.platform.merchant.internal.repository.MerchantRepository;
import com.posadvance.platform.merchant.internal.service.MerchantStatusService;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class MerchantChainManagementHttpTest {
    private final MerchantQueryApi queries = mock(MerchantQueryApi.class);
    private final MerchantRepository merchants = mock(MerchantRepository.class);
    private final MerchantGroupAssignmentRepository bindings = mock(MerchantGroupAssignmentRepository.class);
    private final GroupQueryApi groups = mock(GroupQueryApi.class);
    private final AuthorizationApi authorization = mock(AuthorizationApi.class);
    private final WorkspaceAccessApi access = mock(WorkspaceAccessApi.class);
    private final CurrentActorContextProvider actors = mock(CurrentActorContextProvider.class);
    private final OrganizationBranchApi branches = mock(OrganizationBranchApi.class);
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final MerchantOutboxApi outbox = mock(MerchantOutboxApi.class);
    private MockMvc http;
    private static final AuthorizationDecisionDto PERMIT = AuthorizationDecisionDto.permit(null, "member", "GROUP_OWNER");

    @BeforeEach
    void setup() {
        var service = new MerchantStatusService(merchants, bindings, queries, groups, authorization, access,
                outbox, jdbc, new ObjectMapper());
        http = MockMvcBuilders.standaloneSetup(
                        new MerchantQueryController(queries, actors, access, branches, service),
                        new MerchantWriteController(mock(MerchantWriteApi.class), actors, access, service, branches))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        var jwt = Jwt.withTokenValue("fixture").header("alg", "RS256")
                .issuer("https://test.invalid").subject("subject").build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt, List.of()));
        when(actors.current()).thenReturn(new CurrentActorContext("GROUP", "subject", "member", null,
                "GROUP_OWNER", MembershipDomain.GROUP, null, null, null, null, null, null,
                "https://test.invalid", "ACTIVE", null, null, "group-a", "working", "role"));
        when(groups.findById("group-a")).thenReturn(Optional.of(new GroupSummary("group-a", "A", null, "ACTIVE", 1L)));
    }

    @AfterEach
    void cleanup() { SecurityContextHolder.clearContext(); }

    private static MerchantSummaryDto row(String id, MerchantStatus status) {
        return new MerchantSummaryDto(id, id, null, status);
    }

    private void canManage() {
        when(authorization.author("MERCHANT_MANAGEMENT", "GROUP", "group-a", null, "subject")).thenReturn(PERMIT);
    }

    private void suspension(String id, String source) {
        when(jdbc.queryForList(anyString(), eq(String.class), eq(id)))
                .thenReturn(List.of("{ \"eventType\": \"MERCHANT_SUSPENDED\", \"source\": \"" + source + "\" }"));
    }

    @Test
    void manageIncludesSuspendedButWorkspaceOnlyIncludesActive() throws Exception {
        canManage();
        var active = row("active", MerchantStatus.ACTIVE);
        when(bindings.findLifecycleMerchantIds("group-a", null)).thenReturn(List.of("active", "group-stop", "owner-stop"));
        when(queries.findByIds(anyList())).thenReturn(Map.of("active", active,
                "group-stop", row("group-stop", MerchantStatus.SUSPENDED),
                "owner-stop", row("owner-stop", MerchantStatus.SUSPENDED)));
        suspension("group-stop", "GROUP");
        suspension("owner-stop", "MERCHANT_OWNER");
        when(branches.findActiveMerchantIdsInGroup("group-a")).thenReturn(List.of("active"));
        when(queries.findById("active")).thenReturn(Optional.of(active));

        http.perform(get("/api/v1/merchants/manage").param("groupId", "foreign")).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].merchantId").value("active"))
                .andExpect(jsonPath("$[0].canManageStatus").value(true))
                .andExpect(jsonPath("$[1].status").value("SUSPENDED"))
                .andExpect(jsonPath("$[1].canManageStatus").value(true))
                .andExpect(jsonPath("$[2].canManageStatus").value(false));
        http.perform(get("/api/v1/merchants/workspaces")).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].merchantId").value("active"));
        verify(bindings).findLifecycleMerchantIds("group-a", null);
    }

    @Test
    void directoryOnlyCannotChangeStatusAndNoPermissionDoesNotReadTenant() throws Exception {
        http.perform(get("/api/v1/merchants/manage")).andExpect(status().isForbidden());
        verifyNoInteractions(bindings, queries);
        when(authorization.author("MERCHANT_DIRECTORY", "GROUP", "group-a", null, "subject")).thenReturn(PERMIT);
        when(bindings.findLifecycleMerchantIds("group-a", null)).thenReturn(List.of("active"));
        when(queries.findByIds(List.of("active"))).thenReturn(Map.of("active", row("active", MerchantStatus.ACTIVE)));
        http.perform(get("/api/v1/merchants/manage")).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].canManageStatus").value(false));
        change("active", "SUSPENDED", "QA").andExpect(status().isForbidden());
        verifyNoInteractions(merchants, outbox);
    }

    @Test
    void merchantContextCannotList() throws Exception {
        when(actors.current()).thenReturn(new CurrentActorContext("MERCHANT", "subject", "member", "merchant", "MERCHANT_OWNER"));
        http.perform(get("/api/v1/merchants/manage")).andExpect(status().isForbidden());
        verifyNoInteractions(bindings, queries, authorization);
    }

    @Test
    void rejectsChildWorkspaceEvenWithGroupMembershipAndChecksExplicitGroupId() throws Exception {
        canManage();
        http.perform(get("/api/v1/merchants/manage")
                .header("X-Membership-Domain", "GROUP")
                .header("X-Merchant-Id", "child")
                .header("X-Context-Type", "MERCHANT").header("X-Context-Id", "child"))
                .andExpect(status().isForbidden());
        http.perform(get("/api/v1/merchants/manage").header("X-Context-Type", "MERCHANT")
                .header("X-Context-Id", "child")).andExpect(status().isForbidden());
        http.perform(get("/api/v1/merchants/manage").header("X-Merchant-Id", "child"))
                .andExpect(status().isForbidden());
        http.perform(get("/api/v1/merchants/manage").header("X-Context-Type", "GROUP")
                .header("X-Context-Id", "other-group")).andExpect(status().isForbidden());
        http.perform(patch("/api/v1/merchants/child/status").header("X-Context-Type", "MERCHANT")
                .header("X-Context-Id", "child").contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"SUSPENDED\",\"reason\":\"QA\"}"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(bindings, queries, merchants, outbox);
        http.perform(get("/api/v1/merchants/manage").header("X-Context-Type", "GROUP")
                .header("X-Context-Id", "group-a")).andExpect(status().isOk());
    }

    @Test
    void groupCanSuspendAndRestoreOwnSuspensionThroughExistingEndpoint() throws Exception {
        canManage();
        var entity = Merchant.builder().merchantId("child").status("ACTIVE").build();
        when(bindings.findLifecycleMerchantIds("group-a", "child")).thenReturn(List.of("child"));
        when(merchants.lockForAuthorization("child")).thenReturn(Optional.of(entity));
        when(authorization.lockAndAuthorize("MERCHANT_MANAGEMENT", null, "subject")).thenReturn(PERMIT);
        change("child", "SUSPENDED", "Tạm dừng thử").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUSPENDED"))
                .andExpect(jsonPath("$.suspensionSource").value("GROUP"));
        suspension("child", "GROUP");
        change("child", "ACTIVE", "Mở lại thử").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));
        verify(outbox, times(2)).append(argThat(command -> command.payload() instanceof Map<?, ?> payload && "GROUP".equals(payload.get("source"))));
        verifyNoInteractions(access);
    }

    @Test
    void rejectsForeignChildOwnerSuspensionUnknownProvenanceAndMissingReason() throws Exception {
        canManage();
        change("foreign", "SUSPENDED", "QA").andExpect(status().isForbidden());
        verifyNoInteractions(merchants);
        var entity = Merchant.builder().merchantId("child").status("SUSPENDED").build();
        when(bindings.findLifecycleMerchantIds("group-a", "child")).thenReturn(List.of("child"));
        when(merchants.lockForAuthorization("child")).thenReturn(Optional.of(entity));
        when(authorization.lockAndAuthorize("MERCHANT_MANAGEMENT", null, "subject")).thenReturn(PERMIT);
        change("child", "ACTIVE", "QA").andExpect(status().isForbidden());
        suspension("child", "MERCHANT_OWNER");
        change("child", "ACTIVE", "QA").andExpect(status().isForbidden());
        change("child", "ACTIVE", " ").andExpect(status().isConflict());
        verifyNoInteractions(outbox);
        verify(merchants, never()).flush();
    }

    @Test
    void rechecksLockedGrantsAndBindingBeforeWriting() throws Exception {
        canManage();
        when(bindings.findLifecycleMerchantIds("group-a", "child")).thenReturn(List.of("child"), List.of());
        when(merchants.lockForAuthorization("child")).thenReturn(Optional.of(
                Merchant.builder().merchantId("child").status("ACTIVE").build()));
        when(authorization.lockAndAuthorize("MERCHANT_MANAGEMENT", null, "subject")).thenReturn(PERMIT);
        change("child", "SUSPENDED", "QA").andExpect(status().isForbidden());
        verifyNoInteractions(outbox);
        verify(merchants, never()).flush();
    }

    private org.springframework.test.web.servlet.ResultActions change(String id, String next, String reason)
            throws Exception {
        return http.perform(patch("/api/v1/merchants/{merchantId}/status", id)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"" + next + "\",\"reason\":\"" + reason + "\"}"));
    }
}
