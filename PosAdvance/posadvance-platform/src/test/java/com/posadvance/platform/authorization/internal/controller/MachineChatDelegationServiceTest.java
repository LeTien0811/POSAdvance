package com.posadvance.platform.authorization.internal.controller;

import static org.junit.jupiter.api.Assertions.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.common.exception.BusinessException;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

class MachineChatDelegationServiceTest {
    private final MachineChatDelegationService service = new MachineChatDelegationService(
            new ObjectMapper(), Base64.getUrlEncoder().encodeToString(new byte[32]), "cloud-chat", "service-sub", "core", 900);
    private final CurrentActorContext actor = new CurrentActorContext(
            "MERCHANT", "human", "membership", "m1", "MERCHANT_OWNER", MembershipDomain.MERCHANT,
            null, null, null, 1L, null, null, "issuer", "ACTIVE", null, null, null, "work1", "role1");

    private JwtAuthenticationToken token(String subject, String scope) {
        return new JwtAuthenticationToken(Jwt.withTokenValue("test-only")
                .header("alg", "RS256").subject(subject).audience(List.of("core"))
                .claim("azp", "cloud-chat").claim("scope", scope).build(), List.of());
    }

    @Test
    void proofIsRequestScopeAndServiceBound() {
        String id = UUID.randomUUID().toString();
        String proof = service.issue(actor, id);
        var request = new MachineAuthorizationController.ChatContinuation(id, "human", null, "m1", null,
                "machine.ai.request.execute", proof);
        assertEquals(actor, service.verify(request, token("service-sub", "machine.ai.request.execute")));
        assertThrows(BusinessException.class, () -> service.verify(request, token("human", "machine.ai.request.execute")));
        assertThrows(BusinessException.class, () -> service.verify(request, token("service-sub", "machine.ai.result.publish")));
        var wrongScope = new MachineAuthorizationController.ChatContinuation(id, "human", null, "m2", null,
                "machine.ai.request.execute", proof);
        assertThrows(BusinessException.class, () -> service.verify(wrongScope, token("service-sub", "machine.ai.request.execute")));
        var wrongId = new MachineAuthorizationController.ChatContinuation(UUID.randomUUID().toString(), "human", null, "m1", null,
                "machine.ai.request.execute", proof);
        assertThrows(BusinessException.class, () -> service.verify(wrongId, token("service-sub", "machine.ai.request.execute")));
        var tampered = new MachineAuthorizationController.ChatContinuation(id, "human", null, "m1", null,
                "machine.ai.request.execute", proof + "x");
        assertThrows(BusinessException.class, () -> service.verify(tampered, token("service-sub", "machine.ai.request.execute")));
    }
}
