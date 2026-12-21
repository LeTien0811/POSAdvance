package com.posadvance.platform.authorization.internal.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.admin.api.AdminPorts.AuthorizationPort;
import java.util.UUID;
import com.posadvance.platform.authorization.api.dto.authorization.AuthorizationDecisionDto;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

class MachineAuthorizationControllerTest {
    private final AuthorizationApi authorization = mock(AuthorizationApi.class);
    private final CurrentActorContextProvider actors = mock(CurrentActorContextProvider.class);
    private final AuthorizationPort systemAuthorization = mock(AuthorizationPort.class);
    private final MachineAuthorizationController controller = new MachineAuthorizationController(authorization, actors,
            mock(MachineChatDelegationService.class), systemAuthorization);
    private final JwtAuthenticationToken authentication = new JwtAuthenticationToken(
            Jwt.withTokenValue("synthetic-unit-test-token").header("alg", "RS256")
                    .subject("actor").build(), java.util.List.of());

    @Test
    void forwardedBearerCanOnlyUseExplicitPermissionInCurrentMerchant() {
        when(actors.current()).thenReturn(new CurrentActorContext("MERCHANT", "actor", "member", "m1", "staff"));
        when(authorization.author("machine.document.read", "MERCHANT", "m1", null, "actor"))
                .thenReturn(AuthorizationDecisionDto.permit("m1", "member", "staff"));

        var result = controller.verify(new MachineAuthorizationController.VerifyRequest(
                "machine.document.read", "document", "example", "m1", null), authentication);

        assertEquals("m1", result.merchantId());
        assertEquals(java.util.List.of("machine.document.read"), result.permissions());
    }

    @Test
    void selfDeclaredDelegationAndDifferentMerchantAreDenied() {
        when(actors.current()).thenReturn(new CurrentActorContext("MERCHANT", "actor", "member", "m1", "staff"));

        assertThrows(BusinessException.class, () -> controller.verify(
                new MachineAuthorizationController.VerifyRequest(
                        "machine.document.read", null, null, "m1", "original"), authentication));
        assertThrows(BusinessException.class, () -> controller.verify(
                new MachineAuthorizationController.VerifyRequest(
                        "machine.document.read", null, null, "m2", null), authentication));
        verifyNoInteractions(authorization);
    }

    @Test
    void soleAdminFlagIsOnlyExposedForVerifiedLegalReview() {
        UUID member = UUID.randomUUID();
        when(actors.current()).thenReturn(new CurrentActorContext("SYSTEM", "actor", member.toString(), null, "staff"));
        when(authorization.author("machine.legal.approve", "SYSTEM", member.toString(), null, "actor"))
                .thenReturn(AuthorizationDecisionDto.permit(null, member.toString(), "staff"));
        when(authorization.author("machine.legal.search", "SYSTEM", member.toString(), null, "actor"))
                .thenReturn(AuthorizationDecisionDto.permit(null, member.toString(), "staff"));
        when(systemAuthorization.isSoleActiveSystemAdmin("actor", member)).thenReturn(true);

        var approve = new MachineAuthorizationController.VerifyRequest(
                "machine.legal.approve", "legal_document", "doc-1", null, null);
        var search = new MachineAuthorizationController.VerifyRequest(
                "machine.legal.search", "legal_document", "doc-1", null, null);
        assertEquals(true, controller.verify(approve, authentication).ownerSelfReviewAllowed());
        assertEquals(false, controller.verify(search, authentication).ownerSelfReviewAllowed());
        when(systemAuthorization.isSoleActiveSystemAdmin("actor", member)).thenReturn(false);
        assertEquals(false, controller.verify(approve, authentication).ownerSelfReviewAllowed());
    }
}
