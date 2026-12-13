package com.posadvance.platform.accounting.internal.tax.service;

import com.posadvance.platform.accounting.api.tax.*;
import com.posadvance.platform.accounting.internal.tax.repository.TaxDecisionStore;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import java.time.Instant;
import java.util.UUID;

@Service @RequiredArgsConstructor
public class TaxLocalWriteCoordinator implements TaxCoordinationApi {
    private final TaxProfileAccess access;
    private final TaxDecisionStore store;
    private final TaxCoordinationProperties limits;

    @Override @Transactional(propagation=Propagation.MANDATORY)
    public TaxGuardSnapshot requireForLocalWrite(String storeId,Instant taxPointAt,String expectedProfileVersion,long expectedGuardRevision,UUID correlationId) {
        return coordinate(TaxPermissions.TAX_PROFILE_VIEW,null,storeId,taxPointAt,expectedProfileVersion,expectedGuardRevision,correlationId);
    }

    // Only the narrow Accounting execution adapter calls this; it conveys no profile read authority.
    TaxGuardSnapshot requireForCheckout(String merchantId,String storeId,Instant taxPointAt,String expectedProfileVersion,long expectedGuardRevision,UUID correlationId) {
        if(merchantId==null || merchantId.isBlank()) throw denied();
        return coordinate("POS_OPERATION",merchantId,storeId,taxPointAt,expectedProfileVersion,expectedGuardRevision,correlationId);
    }

    private TaxGuardSnapshot coordinate(String permission,String expectedMerchant,String storeId,Instant taxPointAt,String expectedProfileVersion,long expectedGuardRevision,UUID correlationId) {
        limits.validate();
        if(taxPointAt==null || expectedProfileVersion==null || expectedProfileVersion.isBlank() || expectedGuardRevision<0 || correlationId==null)
            throw denied();
        var before=access.requireLocal(permission);var actor=before.actor();
        if(expectedMerchant!=null && !expectedMerchant.equals(actor.merchantId())) throw denied();
        access.requireStore(actor,storeId);
        store.timeouts(limits,limits.getTransactionTimeoutSeconds()*1000L);
        long revision=store.lock(actor.merchantId());
        var authority=access.requireLocal(permission);
        if(!actor.equals(authority.actor()) || expectedGuardRevision!=revision) throw denied();
        access.requireStore(actor,storeId);
        var now=store.now(actor.merchantId());
        var atPoint=store.effective(actor.merchantId(),taxPointAt);var atWrite=store.effective(actor.merchantId(),now);
        if(atPoint.size()!=1 || atWrite.size()!=1 || !expectedProfileVersion.equals(atPoint.getFirst().profileVersionId()) ||
                !expectedProfileVersion.equals(atWrite.getFirst().profileVersionId())) throw denied();
        var active=atWrite.getFirst();var deadline=now.plusSeconds(limits.getTransactionTimeoutSeconds());
        String assertion=store.assertAtCommit(actor.merchantId(),expectedProfileVersion,revision,taxPointAt,deadline,correlationId);
        return new TaxGuardSnapshot(actor.merchantId(),expectedProfileVersion,revision,active.effectiveFrom(),active.effectiveTo(),deadline,assertion);
    }
    private static TaxResolutionException denied() {return new TaxResolutionException("TAX_PROFILE_STALE","Re-resolve/requote under the current Merchant tax timeline");}
}
