package com.posadvance.platform.authorization.internal.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.posadvance.platform.authorization.api.AuthorizationApi;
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
    private final MachineAuthorizationController controller = new MachineAuthorizationController(authorization, actors,
            mock(MachineChatDelegationService.class));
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
}
