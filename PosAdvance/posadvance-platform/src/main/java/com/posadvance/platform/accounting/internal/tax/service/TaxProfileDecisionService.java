package com.posadvance.platform.accounting.internal.tax.service;

import com.posadvance.platform.accounting.api.tax.*;
import com.posadvance.platform.accounting.internal.tax.domain.TaxpayerProfileVersion;
import com.posadvance.platform.accounting.internal.tax.repository.*;
import com.posadvance.platform.common.context.CurrentActorContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.*;
import org.springframework.transaction.support.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.sql.SQLException;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.*;

@Service @RequiredArgsConstructor
public class TaxProfileDecisionService {
    private final TaxProfileAccess access;
    private final TaxpayerProfileVersionRepository versions;
    private final TaxDecisionStore store;
    private final PlatformTransactionManager transactions;
    private final TaxCoordinationProperties limits;

    public TaxDecisionResponse decide(TaxDecisionRequest request,UUID key) {
        validate(request,key);limits.validate();
        if (TransactionSynchronizationManager.isActualTransactionActive()) throw invalid("TAX_OUTER_TRANSACTION","Decision operation must own its transaction");
        long deadline=System.nanoTime()+limits.getOperationDeadlineMs()*1000000L;
        var actorRef=new AtomicReference<CurrentActorContext>();var hashRef=new AtomicReference<String>();
        for(int attempt=0;;attempt++) {
            var rolledBack=new AtomicBoolean();
            try {
                var tx=template(deadline,false);
                return tx.execute(status -> {
                    TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                        @Override public void afterCompletion(int completion) {rolledBack.set(completion==STATUS_ROLLED_BACK);}
                    });
                    var actor=access.currentForLocalOperation();
                    if (actorRef.get()!=null && !actorRef.get().equals(actor)) throw invalid("TAX_ACTOR_CHANGED","Selected actor changed during operation");
                    actorRef.set(actor);
                    store.timeouts(limits,remaining(deadline));
                    long revision=store.lock(actor.merchantId());
                    var authority=access.requireLocal(permission(request.action()));
                    if (!authority.actor().equals(actor)) throw invalid("TAX_ACTOR_CHANGED","Authority changed during operation");
                    String hash=digest(store.write(List.of(request,actor.keycloakUserId(),actor.membershipId())));hashRef.set(hash);
                    var prior=store.byKey(actor.merchantId(),key);
                    if (prior.isPresent()) return replay(prior.get(),hash);
                    if (revision!=request.expectedGuardRevision()) throw invalid("TAX_REVISION_STALE","Merchant Tax revision changed");
                    var version=versions.findByProfileVersionIdAndMerchantId(request.profileVersionId(),actor.merchantId())
                            .orElseThrow(() -> invalid("TAX_PROFILE_MISSING","Revision not found in selected Merchant"));
                    if (!actor.merchantId().equals(version.getMerchantId())) throw invalid("TAX_PROFILE_MISSING","Revision not found in selected Merchant");
                    version.validate();
                    var previousAction=store.latestAction(actor.merchantId(),version.getProfileVersionId());
                    if (request.action()!=TaxDecisionAction.REVOKE && previousAction.isPresent() && previousAction.get()!=TaxDecisionAction.SUBMIT)
                        throw invalid("TAX_DECISION_TERMINAL","Use a new immutable revision after a completed decision");
                    Instant recorded=store.now(actor.merchantId());
                    Instant effective=request.effectiveFrom()==null?recorded:request.effectiveFrom();
                    if (effective.isBefore(recorded)) throw invalid("TAX_BACKDATE_UNSUPPORTED","Historical changes require a separate adjustment workflow");
                    boolean own=version.getChangedBy().equals(actor.keycloakUserId());
                    boolean approving=request.action()==TaxDecisionAction.APPROVE || request.action()==TaxDecisionAction.SUPERSEDE;
                    boolean owner="MERCHANT_OWNER".equals(actor.membershipType()) || "GROUP_OWNER".equals(actor.membershipType());
                    if (approving && own && (!owner || !request.ownerSelfApprovalConfirmed()))
                        throw invalid("TAX_SELF_APPROVAL_DENIED","Only an explicitly confirmed backend Owner may self approve");
                    if (approving && (request.legalReference()==null || request.legalReference().isBlank()))
                        throw invalid("TAX_EVIDENCE_REQUIRED","Profile approval requires an explicit reference; it does not approve tax rates");
                    String eventId=UUID.randomUUID().toString();
                    var before=store.timeline(actor.merchantId());
                    var after=transition(before,request,effective,eventId);
                    if (approving) version.toEffectiveProfile(effective,request.effectiveTo());
                    var authorityEvidence=new LinkedHashMap<String,Object>();
                    authorityEvidence.put("permission",authority.permission());authorityEvidence.put("decisionId",authority.decisionId());
                    authorityEvidence.put("reason",authority.reason());authorityEvidence.put("membershipType",actor.membershipType());
                    authorityEvidence.put("membershipVersion",authority.membershipVersion());authorityEvidence.put("merchantId",actor.merchantId());
                    authorityEvidence.put("ownerSelfConfirmation",approving && own && request.ownerSelfApprovalConfirmed());
                    String contentHash=digest(store.write(Arrays.asList(version.response(),version.getVersionNumber(),
                            version.getChangedBy(),version.getChangeReason(),version.getApprovedBy(),version.getApprovedAt(),version.getApprovalEvidence())));
                    var event=new TaxDecisionResponse(eventId,actor.merchantId(),revision+1,request.action(),version.getProfileVersionId(),request.replacesVersionId(),
                            actor.keycloakUserId(),actor.membershipId(),store.write(authorityEvidence),approving && own,contentHash,request.reason(),request.evidence(),
                            request.legalReference(),effective,recorded,key.toString(),request.correlationId().toString(),before,after);
                    store.append(event,hash);store.replace(actor.merchantId(),after);store.advance(actor.merchantId(),revision);
                    if (remaining(deadline)<=0) throw invalid("TAX_DEADLINE_EXCEEDED","Tax operation deadline exceeded");
                    return event;
                });
            } catch (RuntimeException failure) {
                String state=sqlState(failure);
                if (rolledBack.get() && Set.of("40P01","40001","55P03").contains(state) && attempt<limits.getMaxRetries() &&
                        remaining(deadline)>limits.getBackoffMaxMs()+limits.getLockTimeoutMs()+100L) {
                    long pause=ThreadLocalRandom.current().nextLong(limits.getBackoffMinMs(),limits.getBackoffMaxMs()+1L);
                    try {Thread.sleep(pause);} catch(InterruptedException interrupted) {Thread.currentThread().interrupt();throw invalid("TAX_INTERRUPTED","Tax operation interrupted");}
                    continue;
                }
                // Connection/commit uncertainty is resolved with a fresh durable read, never blind replay.
                if (!rolledBack.get() && actorRef.get()!=null && hashRef.get()!=null &&
                        (state.startsWith("08") || (state.isBlank() && failure instanceof TransactionSystemException))) {
                    Optional<TaxDecisionStore.StoredDecision> found;
                    try {
                        found=template(deadline,true).execute(status -> {
                            var authority=access.requireLocal(permission(request.action()));
                            if (!actorRef.get().merchantId().equals(authority.actor().merchantId()) ||
                                    !actorRef.get().membershipId().equals(authority.actor().membershipId()) ||
                                    !actorRef.get().keycloakUserId().equals(authority.actor().keycloakUserId()))
                                throw invalid("TAX_ACTOR_CHANGED","Actor changed during commit resolution");
                            return store.byKey(actorRef.get().merchantId(),key);
                        });
                    } catch (RuntimeException resolutionFailure) {
                        throw new TaxResolutionException("TAX_COMMIT_UNCERTAIN",actorRef.get().merchantId(),
                                "Commit outcome unresolved; inspect durable idempotency before any replay",resolutionFailure);
                    }
                    if (found!=null && found.isPresent()) return replay(found.get(),hashRef.get());
                    throw invalid("TAX_COMMIT_UNCERTAIN","Commit outcome unresolved; inspect durable idempotency before any replay");
                }
                if (Set.of("40P01","40001","55P03").contains(state))
                    throw new TaxResolutionException("TAX_RETRY_EXHAUSTED",null,"Tax database contention exceeded the safe retry budget",failure);
                throw failure;
            }
        }
    }

    public TaxTimelineResponse timeline(Instant recordedAsOf) {
        var actor=access.require(TaxPermissions.TAX_PROFILE_VIEW);
        var last=store.latest(actor.merchantId(),recordedAsOf);
        if (!store.projectionMatches(actor.merchantId())) throw invalid("TAX_PROJECTION_INVALID","Decision history and timeline differ");
        return new TaxTimelineResponse(actor.merchantId(),last.map(x->x.event().revision()).orElse(0L),recordedAsOf,
                last.map(x->x.event().afterTimeline()).orElse(List.of()));
    }
    public List<TaxDecisionResponse> history(int size) {
        var actor=access.require(TaxPermissions.TAX_PROFILE_VIEW);
        if (size<1 || size>100) throw invalid("TAX_INPUT_INVALID","Decision history size must be 1..100");
        return store.history(actor.merchantId(),size);
    }
    private TransactionTemplate template(long deadline,boolean readOnly) {
        long remaining=remaining(deadline);if (remaining<=0) throw invalid("TAX_DEADLINE_EXCEEDED","Tax operation deadline exceeded");
        var tx=new TransactionTemplate(transactions);tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);tx.setReadOnly(readOnly);
        tx.setTimeout((int)Math.max(1,Math.min(limits.getTransactionTimeoutSeconds(),(remaining+999)/1000)));return tx;
    }
    static List<TaxTimelineEntry> transition(List<TaxTimelineEntry> before,TaxDecisionRequest r,Instant effective,String event) {
        var after=new ArrayList<TaxTimelineEntry>();boolean touched=false;
        boolean adds=r.action()==TaxDecisionAction.APPROVE || r.action()==TaxDecisionAction.SUPERSEDE;
        if (r.effectiveTo()!=null && !effective.isBefore(r.effectiveTo())) throw invalid("TAX_INPUT_INVALID","Effective interval must be nonempty");
        for(var entry:before) {
            boolean closes=(r.action()==TaxDecisionAction.REVOKE && entry.profileVersionId().equals(r.profileVersionId())) ||
                    (r.action()==TaxDecisionAction.SUPERSEDE && entry.profileVersionId().equals(r.replacesVersionId()) && entry.contains(effective));
            if (closes && (entry.effectiveTo()==null || effective.isBefore(entry.effectiveTo()))) {
                touched=true;
                if (entry.effectiveFrom().isBefore(effective)) after.add(new TaxTimelineEntry(entry.profileVersionId(),entry.effectiveFrom(),effective,event));
            } else after.add(entry);
        }
        if ((r.action()==TaxDecisionAction.REVOKE || r.action()==TaxDecisionAction.SUPERSEDE) && !touched)
            throw invalid("TAX_PROFILE_NOT_EFFECTIVE","Target profile is stale or already revoked");
        if ((r.action()==TaxDecisionAction.SUBMIT || r.action()==TaxDecisionAction.REJECT) && before.stream().anyMatch(e->e.profileVersionId().equals(r.profileVersionId())))
            throw invalid("TAX_PROFILE_ALREADY_DECIDED","An effective profile requires explicit revocation");
        if (adds) after.add(new TaxTimelineEntry(r.profileVersionId(),effective,r.effectiveTo(),event));
        after.sort(Comparator.comparing(TaxTimelineEntry::effectiveFrom).thenComparing(TaxTimelineEntry::profileVersionId).thenComparing(TaxTimelineEntry::decisionEventId));
        for(int i=1;i<after.size();i++) if(after.get(i-1).effectiveTo()==null || after.get(i).effectiveFrom().isBefore(after.get(i-1).effectiveTo()))
            throw invalid("TAX_PROFILE_OVERLAP","Conflicting Merchant effective profiles");
        return List.copyOf(after);
    }
    private static void validate(TaxDecisionRequest r,UUID key) {
        // TAX-UNLOCK-1: CONFIGURE chỉ do TaxConfigurationService tạo, không qua đường quyết định cũ.
        if (r==null || key==null || r.action()==null || r.action()==TaxDecisionAction.CONFIGURE || r.profileVersionId()==null || r.profileVersionId().isBlank() ||
                r.reason()==null || r.reason().isBlank() || r.reason().length()>1000 || r.evidence()==null || r.evidence().isBlank() ||
                r.evidence().length()>4000 || r.correlationId()==null || r.expectedGuardRevision()==null || r.expectedGuardRevision()<0 ||
                (r.effectiveFrom()!=null && r.effectiveFrom().getNano()%1000!=0) || (r.effectiveTo()!=null && r.effectiveTo().getNano()%1000!=0) ||
                (r.action()==TaxDecisionAction.SUPERSEDE && (r.replacesVersionId()==null || r.replacesVersionId().equals(r.profileVersionId()))) ||
                (r.action()!=TaxDecisionAction.SUPERSEDE && r.replacesVersionId()!=null) ||
                ((r.action()==TaxDecisionAction.REVOKE || r.action()==TaxDecisionAction.REJECT || r.action()==TaxDecisionAction.SUBMIT) && r.effectiveTo()!=null))
            throw invalid("TAX_INPUT_INVALID","Complete, unambiguous decision and idempotency evidence required");
    }
    private static TaxDecisionResponse replay(TaxDecisionStore.StoredDecision stored,String hash) {
        if (!hash.equals(stored.requestHash())) throw invalid("TAX_IDEMPOTENCY_CONFLICT","Idempotency key already used for a different decision");
        return stored.event();
    }
    public static String permission(TaxDecisionAction action) {
        return switch(action) {case REVOKE->TaxPermissions.TAX_REVOKE;case SUBMIT->TaxPermissions.TAX_PROFILE_CHANGE_REQUEST;case CONFIGURE->TaxPermissions.TAX_PROFILE_MANAGEMENT;default->TaxPermissions.TAX_PROFILE_APPROVAL;};
    }
    public static String sqlState(Throwable failure) {
        var seen=Collections.newSetFromMap(new IdentityHashMap<Throwable,Boolean>());
        for(Throwable t=failure;t!=null && seen.add(t);t=t.getCause()) if(t instanceof SQLException sql && sql.getSQLState()!=null) return sql.getSQLState();
        return "";
    }
    private static long remaining(long deadline) {return (deadline-System.nanoTime())/1000000;}
    private static String digest(String s) {
        try {return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));}
        catch(NoSuchAlgorithmException ex) {throw new IllegalStateException("SHA-256 unavailable",ex);}
    }
    private static TaxResolutionException invalid(String code,String message) {return new TaxResolutionException(code,message);}
}
