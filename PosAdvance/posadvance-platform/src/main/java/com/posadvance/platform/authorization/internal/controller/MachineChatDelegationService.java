package com.posadvance.platform.authorization.internal.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.exception.BusinessException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Service;

/** Narrow proof for background CHAT; never grants arbitrary user impersonation or business tools. */
@Service
public class MachineChatDelegationService {
    private static final Set<String> ACTIONS = Set.of("machine.ai.request.execute", "machine.ai.result.publish");
    private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder DECODER = Base64.getUrlDecoder();
    private final ObjectMapper mapper;
    private final byte[] key;
    private final String clientId;
    private final String serviceSubject;
    private final String audience;
    private final long ttl;

    public record Proof(String purpose, String requestId, CurrentActorContext actor, long expiresAt) {}

    public MachineChatDelegationService(ObjectMapper mapper,
            @Value("${machine.chat.delegation-secret:}") String secret,
            @Value("${machine.chat.service-client-id:}") String clientId,
            @Value("${machine.chat.service-subject:}") String serviceSubject,
            @Value("${machine.chat.service-audience:}") String audience,
            @Value("${machine.chat.delegation-ttl-seconds:900}") long ttl) {
        this.mapper = mapper;
        byte[] decoded;
        try { decoded = DECODER.decode(secret); } catch (IllegalArgumentException ex) { decoded = new byte[0]; }
        this.key = decoded;
        this.clientId = clientId;
        this.serviceSubject = serviceSubject;
        this.audience = audience;
        this.ttl = ttl;
    }

    private void requireConfigured() {
        if (key.length < 32 || clientId.isBlank() || serviceSubject.isBlank() || audience.isBlank() || ttl <= 0) {
            throw new BusinessException("MACHINE_CHAT_DELEGATION_NOT_CONFIGURED", HttpStatus.SERVICE_UNAVAILABLE);
        }
    }

    public String issue(CurrentActorContext actor, String requestId) {
        requireConfigured();
        if (actor == null || actor.subject() == null || actor.membershipId() == null
                || actor.workingId() == null || actor.issuer() == null || "SYSTEM".equals(actor.membershipScope())) {
            throw denied();
        }
        try {
            String canonicalId = UUID.fromString(requestId).toString();
            if (!canonicalId.equals(requestId)) throw denied();
            byte[] payload = mapper.writeValueAsBytes(new Proof("CHAT_V1", canonicalId, actor,
                    Instant.now().getEpochSecond() + ttl));
            String encoded = ENCODER.encodeToString(payload);
            return encoded + "." + ENCODER.encodeToString(mac(encoded));
        } catch (BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            throw denied();
        }
    }

    public CurrentActorContext verify(MachineAuthorizationController.ChatContinuation request,
                                     JwtAuthenticationToken authentication) {
        requireConfigured();
        if (request == null || request.permission() == null || !ACTIONS.contains(request.permission())
                || authentication == null || !authentication.isAuthenticated()) throw denied();
        var jwt = authentication.getToken();
        Object scopes = jwt.getClaims().get("scope");
        if (!clientId.equals(jwt.getClaims().get("azp")) || !serviceSubject.equals(jwt.getSubject())
                || jwt.getAudience() == null || !jwt.getAudience().contains(audience)
                || !(scopes instanceof String scope)
                || !Arrays.asList(scope.split("\\s+")).contains(request.permission())) throw denied();
        if (request.delegation() == null || request.delegation().length() > 16384) throw denied();
        try {
            String[] parts = request.delegation().split("\\.", -1);
            if (parts.length != 2 || !MessageDigest.isEqual(mac(parts[0]), DECODER.decode(parts[1]))) throw denied();
            Proof proof = mapper.readValue(DECODER.decode(parts[0]), Proof.class);
            CurrentActorContext actor = proof.actor();
            if (!"CHAT_V1".equals(proof.purpose()) || proof.expiresAt() <= Instant.now().getEpochSecond()
                    || !Objects.equals(proof.requestId(), request.requestId()) || actor == null
                    || !Objects.equals(actor.subject(), request.actorSubject())
                    || !Objects.equals(actor.groupId(), request.groupId())
                    || !Objects.equals(actor.merchantId(), request.merchantId())
                    || !Objects.equals(actor.storeId(), request.storeId())
                    || "SYSTEM".equals(actor.membershipScope())) throw denied();
            return actor;
        } catch (BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            throw denied();
        }
    }

    private byte[] mac(String data) throws java.security.GeneralSecurityException {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key, "HmacSHA256"));
        return mac.doFinal(data.getBytes(StandardCharsets.US_ASCII));
    }

    private static BusinessException denied() {
        return new BusinessException("MACHINE_CHAT_DELEGATION_DENIED", HttpStatus.FORBIDDEN);
    }
}
