package com.posadvance.platform.accounting.api.tax;

import java.time.Instant;
import java.util.List;

/** Immutable internal approval evidence; not certification of tax rates or taxpayer legal eligibility. */
public record TaxDecisionResponse(String eventId,String merchantId,long revision,TaxDecisionAction action,
        String profileVersionId,String replacesVersionId,String actorUserId,String actorMembershipId,
        String authorizationEvidence,boolean ownerSelfApproval,String contentHash,String reason,
        String evidence,String legalReference,Instant effectiveAt,Instant recordedAt,
        String idempotencyKey,String correlationId,List<TaxTimelineEntry> beforeTimeline,List<TaxTimelineEntry> afterTimeline) {
    public TaxDecisionResponse { beforeTimeline=List.copyOf(beforeTimeline);afterTimeline=List.copyOf(afterTimeline); }
}
