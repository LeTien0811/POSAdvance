package com.posadvance.platform.admin.internal.application;

import com.posadvance.platform.admin.api.AdminContracts.*;
import com.posadvance.platform.admin.api.SupportGrantQueryApi;
import com.posadvance.platform.admin.internal.persistence.entity.SupportAccessRequestEntity;
import com.posadvance.platform.admin.internal.persistence.repository.SupportAccessRequestRepository;
import com.posadvance.platform.admin.api.AdminPorts.MerchantPort;
import com.posadvance.platform.admin.internal.web.ApiProblem;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.util.*;

/** A controlled APPROVAL RECORD, not impersonation, and not a direct role grant. */
@Service
public class SupportAccessService implements SupportGrantQueryApi {
    private final SupportAccessRequestRepository repo;private final AdminAuditWriter audit;
    private final MerchantPort merchant;
    public SupportAccessService(SupportAccessRequestRepository repo,AdminAuditWriter audit,MerchantPort merchant){this.repo=repo;this.audit=audit;this.merchant=merchant;}
    private SupportRequest view(SupportAccessRequestEntity e){return new SupportRequest(e.getId(),e.getTargetMerchantId(),e.getAction(),e.getPurpose(),e.getExpiresAt(),e.getStatus(),e.getRequesterUserId(),e.getReviewerUserId());}
    @Transactional
    public SupportRequest request(CreateSupportRequest input,SystemAccessGuard.SystemActor actor,int maxMinutes){
        if(input==null||input.targetMerchantId()==null||input.targetMerchantId().isBlank()
            || input.purpose()==null||input.purpose().isBlank()||input.purpose().length()>500
            || !"MERCHANT_VIEW".equals(input.action())||input.expiresAt()==null)throw ApiProblem.bad("Invalid support request; V1 allows MERCHANT_VIEW only");
        Instant now=Instant.now();
        if(!input.expiresAt().isAfter(now.plusSeconds(1)) || input.expiresAt().isAfter(now.plusSeconds(maxMinutes*60L)))throw ApiProblem.bad("Expiry beyond configured limit");
        if(!merchant.isExistingMerchant(input.targetMerchantId()))throw ApiProblem.notFound("Merchant not found");
        SupportAccessRequestEntity e=new SupportAccessRequestEntity();e.setId(UUID.randomUUID());
        e.setTargetMerchantId(input.targetMerchantId());e.setAction(input.action());e.setPurpose(input.purpose().trim());
        e.setExpiresAt(input.expiresAt());e.setStatus("PENDING");e.setRequesterUserId(actor.keycloakUserId());
        e.setRequesterMembershipId(actor.membershipId());e.setCreatedAt(now);
        repo.save(e);audit.record(actor,"SUPPORT_ACCESS_REQUESTED","MERCHANT",input.targetMerchantId(),input.purpose());
        return view(e);
    }
    @Transactional(readOnly=true)
    public List<SupportRequest> mine(String actorUserId){return repo.findByRequesterUserIdOrderByCreatedAtDesc(actorUserId).stream().map(this::view).toList();}
    @Transactional
    public SupportRequest decide(UUID id,boolean approve,SupportDecision input,SystemAccessGuard.SystemActor actor){
        if(input==null||input.reason()==null||input.reason().isBlank())throw ApiProblem.bad("Decision reason required");
        SupportAccessRequestEntity e=repo.findById(id).orElseThrow(()->ApiProblem.notFound("Support request not found"));
        if(!"PENDING".equals(e.getStatus()))throw ApiProblem.conflict("Support request already decided");
        if(!e.getExpiresAt().isAfter(Instant.now()))throw ApiProblem.conflict("Support request expired");
        if(e.getRequesterUserId().equals(actor.keycloakUserId()))throw ApiProblem.denied();
        e.setStatus(approve?"APPROVED":"DENIED");e.setReviewerUserId(actor.keycloakUserId());
        e.setDecisionReason(input.reason().trim());e.setDecidedAt(Instant.now());repo.flush();
        audit.record(actor,approve?"SUPPORT_ACCESS_APPROVED":"SUPPORT_ACCESS_DENIED","SUPPORT_REQUEST",id.toString(),input.reason());
        return view(e);
    }
    @Transactional
    public SupportRequest revoke(UUID id,SupportDecision input,SystemAccessGuard.SystemActor actor){
        if(input==null||input.reason()==null||input.reason().isBlank())throw ApiProblem.bad("Revocation reason required");
        SupportAccessRequestEntity e=repo.findById(id).orElseThrow(()->ApiProblem.notFound("Support request not found"));
        if(!"APPROVED".equals(e.getStatus()))throw ApiProblem.conflict("Only approved grants can be revoked");
        e.setStatus("REVOKED");e.setReviewerUserId(actor.keycloakUserId());e.setDecisionReason(input.reason().trim());e.setDecidedAt(Instant.now());repo.flush();
        audit.record(actor,"SUPPORT_ACCESS_REVOKED","SUPPORT_REQUEST",id.toString(),input.reason());
        return view(e);
    }
    @Override @Transactional(readOnly=true)
    public boolean hasApprovedGrant(UUID id,String userId,String merchantId,String action){
        if(id==null||userId==null||merchantId==null||action==null)return false;
        return repo.findById(id).filter(e->"APPROVED".equals(e.getStatus()))
             .filter(e->e.getExpiresAt().isAfter(Instant.now()))
             .filter(e->e.getRequesterUserId().equals(userId))
             .filter(e->e.getTargetMerchantId().equals(merchantId))
             .filter(e->e.getAction().equals(action)).isPresent();
    }
}
