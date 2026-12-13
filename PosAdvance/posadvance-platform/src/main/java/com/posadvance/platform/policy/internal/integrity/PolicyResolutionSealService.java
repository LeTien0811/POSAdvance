package com.posadvance.platform.policy.internal.integrity;

import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.policy.api.dto.PolicyResolutionRequest;
import com.posadvance.platform.policy.api.dto.PolicyResolutionResponse;
import org.springframework.stereotype.Component;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.List;

/** Process-local LIVE origin proof, issued only by PM-09. Not a historical attestation,
 * legal approval, distributed key contract, authorization grant, or contentHash.
 */
@Component
public class PolicyResolutionSealService {
    private static final String PREFIX = "pm09-hmac-v1:";
    private final SecretKeySpec key;
    private final CurrentActorContextProvider actors;

    public PolicyResolutionSealService(CurrentActorContextProvider actors) {
        this.actors = actors;
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        this.key = new SecretKeySpec(bytes, "HmacSHA256");
        java.util.Arrays.fill(bytes, (byte) 0);
    }

    public PolicyResolutionResponse seal(PolicyResolutionRequest request, PolicyResolutionResponse response) {
        return new PolicyResolutionResponse(response.resolutionStatus(), response.resolvedPolicies(), response.diagnostics(),
                response.lineage(), response.resolvedAt(), signature(request, response));
    }

    public boolean verify(PolicyResolutionRequest request, PolicyResolutionResponse response) {
        if (response == null || response.originProof() == null || !response.originProof().startsWith(PREFIX)
                || response.originProof().length() != PREFIX.length() + 64) return false;
        return MessageDigest.isEqual(signature(request, response).getBytes(StandardCharsets.UTF_8),
                response.originProof().getBytes(StandardCharsets.UTF_8));
    }

    public List<String> actorEvidence() {
        var actor = actors.current();
        return List.of(actor.keycloakUserId(), actor.membershipId());
    }

    private String signature(PolicyResolutionRequest request, PolicyResolutionResponse response) {
        var unsigned = new PolicyResolutionResponse(response.resolutionStatus(), response.resolvedPolicies(),
                response.diagnostics(), response.lineage(), response.resolvedAt());
        byte[] data = PolicyEvaluationCanonicalData.encode(List.of("PM09_ORIGIN_V1", request, unsigned, actorEvidence()));
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(key);
            return PREFIX + HexFormat.of().formatHex(mac.doFinal(data));
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Policy origin integrity unavailable", ex);
        }
    }
}
