package com.posadvance.platform.policy.api.dto;

/** Returned ONLY by an authorized, persisted Domain query. A hash is not authority by itself.
 * Domain should omit transient originProof when persisting the original evaluation payload.
 */
public record PolicyDecisionEvidence(PolicyDecisionEvidenceReference reference, String evaluationActorUserId,
        String evaluationMembershipId, PolicyEvaluationRequest evaluation, PolicyEvaluationResponse outcome,
        boolean mayRevealNumericDetails) { }
