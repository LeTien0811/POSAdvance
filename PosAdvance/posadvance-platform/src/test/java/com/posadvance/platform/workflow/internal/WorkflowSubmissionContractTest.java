package com.posadvance.platform.workflow.internal;

import com.posadvance.platform.workflow.internal.persistence.ApprovalEvent;
import com.posadvance.platform.workflow.internal.persistence.ApprovalEventRepository;
import com.posadvance.platform.workflow.internal.persistence.ApprovalRequest;
import com.posadvance.platform.workflow.internal.persistence.ApprovalRequestRepository;
import com.posadvance.platform.workflow.internal.persistence.WorkflowDispatchRepository;
import com.posadvance.platform.workflow.api.*;
import com.posadvance.platform.common.spi.AuthorizationFenceApi;
import com.posadvance.platform.common.context.*;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.membership.api.MemberContextApi;
import com.posadvance.platform.membership.api.invitation.InvitationDeliveryApi;
import com.posadvance.platform.merchant.api.merchant.MerchantStoreAssignmentApi;
import com.posadvance.platform.store.api.StoreQueryApi;
import com.posadvance.platform.notification.api.NotificationApi;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.ObjectProvider;
import org.mockito.ArgumentCaptor;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
/** NOT RUN. Offline source fixture, not proof of database rollback or concurrent transactions. */
class WorkflowSubmissionContractTest {
    private final ApprovalRequestRepository requests=mock(ApprovalRequestRepository.class);private final ApprovalEventRepository events=mock(ApprovalEventRepository.class);private final WorkflowDispatchRepository outbox=mock(WorkflowDispatchRepository.class);
    private final CurrentActorContextProvider actors=mock(CurrentActorContextProvider.class);private final MemberContextApi authority=mock(MemberContextApi.class);private final com.posadvance.platform.common.spi.ScopedPermissionApi auth=mock(com.posadvance.platform.common.spi.ScopedPermissionApi.class);private final AuthorizationFenceApi fences=mock(AuthorizationFenceApi.class);
    private final ObjectMapper mapper=new ObjectMapper();private final ApprovalCanonical canonical=new ApprovalCanonical(mapper);private final ApprovalCommandHandler handler=mock(ApprovalCommandHandler.class);private final ObjectProvider<ApprovalCommandHandler> handlers=mock(ObjectProvider.class);
    private final ObjectProvider<InvitationDeliveryApi> invitationDelivery=mock(ObjectProvider.class);
    private final WorkflowSubmission service=new WorkflowSubmission(requests,events,outbox,actors,authority,mock(StoreQueryApi.class),mock(MerchantStoreAssignmentApi.class),auth,fences,mock(NotificationApi.class),invitationDelivery,new ApprovalCommandRegistry(handlers),canonical,mapper);
    private final RequiresApproval rule=mock(RequiresApproval.class);private final CurrentActorContext actor=new CurrentActorContext("MERCHANT","user","member","m","MERCHANT_STAFF",MembershipDomain.MERCHANT,null,null,null,1L,"assignment",1L,"realm","ACTIVE",null,null);
    private final Object[] payload={Map.of("version",1,"code","SYNTHETIC")};private int mutations;
    @BeforeEach void setup(){
        org.springframework.test.util.ReflectionTestUtils.setField(service,"entityManager",mock(jakarta.persistence.EntityManager.class));
        when(actors.current()).thenReturn(actor);
        when(authority.refreshCurrentContext(any())).thenReturn(actor);
        when(authority.initMemberContext(eq(MembershipDomain.MERCHANT),eq("m"),nullable(String.class))).thenReturn(actor);
        when(authority.resolveWorkflowMember(any())).thenReturn(actor);
        when(authority.lockWorkflowMember(any())).thenReturn(actor);
        when(handlers.orderedStream()).thenAnswer(i->java.util.stream.Stream.of(handler));when(handler.types()).thenReturn(Set.of("ROLE_CREATE"));when(handler.prepare(anyString(),anyString(),any())).thenReturn(new ApprovalCommandHandler.Prepared("m",null,List.of(),List.of(),List.of(),Map.of("resource","1")));
        when(fences.withinMany(anyString(),anyList(),anyList(),anyList(),anyList(),anyList(),any())).thenAnswer(i->((java.util.function.Supplier<?>)i.getArgument(6)).get());
        when(rule.type()).thenReturn("ROLE_CREATE");when(rule.requestPermission()).thenReturn("ROLE_MANAGEMENT");when(rule.approvalPermission()).thenReturn("ROLE_REQUEST_APPROVAL");
        when(requests.lockByKey(anyString())).thenReturn(Optional.empty());when(auth.allowed(any(),eq("ROLE_MANAGEMENT"))).thenReturn(true);
    }
    private WorkflowSubmission.Outcome submit(){return service.submit(rule,payload,"unit-key-001",Map.class,()->{mutations++;return Map.of("id","result");});}
    @AfterEach void clear(){ApprovalExecutionScope.CURRENT.remove();ApprovalExecutionScope.REPLAY_ENTRY.remove();}
    @Test void actionAndApprovalProduceAuditedAtomicCommand(){when(auth.allowed(any(),eq("ROLE_REQUEST_APPROVAL"))).thenReturn(true);assertEquals(Map.of("id","result"),submit().result());assertEquals(1,mutations);var capture=ArgumentCaptor.forClass(ApprovalEvent.class);verify(events,times(2)).save(capture.capture());assertEquals(List.of("AUTO_APPROVAL","APPLIED"),capture.getAllValues().stream().map(ApprovalEvent::getEventType).toList());assertNull(ApprovalExecutionScope.CURRENT.get());}
    @Test void absentEligibleApproverDeniesWithoutMutation(){when(authority.findWorkflowMembers("m",null)).thenReturn(List.of());assertThrows(BusinessException.class,this::submit);assertEquals(0,mutations);verifyNoInteractions(events);}
    @Test void approvalCannotReplaceAction(){when(auth.allowed(any(),eq("ROLE_MANAGEMENT"))).thenReturn(false);when(auth.allowed(any(),eq("ROLE_REQUEST_APPROVAL"))).thenReturn(true);assertThrows(BusinessException.class,this::submit);assertEquals(0,mutations);verifyNoInteractions(events);}
    @Test void inactiveRequesterDeniedBeforePersistence(){when(authority.refreshCurrentContext(any())).thenThrow(new BusinessException("INACTIVE",org.springframework.http.HttpStatus.FORBIDDEN));assertThrows(BusinessException.class,this::submit);assertEquals(0,mutations);verifyNoInteractions(requests,events);}
    @Test void sameKeyDifferentPayloadNeverExecutes(){var r=new ApprovalRequest();r.setProposalHash("different");when(requests.findByRequestKey(anyString())).thenReturn(Optional.of(r));assertThrows(BusinessException.class,this::submit);assertEquals(0,mutations);}
    @Test void replayReadsCommittedReceiptBeforeChangedSourceVersions(){var r=new ApprovalRequest();r.setMerchantId("m");r.setProposalHash(ApprovalCanonical.hash(canonical.args(payload)));r.setRequestPermission("ROLE_MANAGEMENT");r.setStatus("APPLIED");r.setResult("{\"id\":\"prior\"}");when(requests.findByRequestKey(anyString())).thenReturn(Optional.of(r));assertEquals(Map.of("id","prior"),submit().result());assertEquals(0,mutations);verify(handler, never()).prepare(anyString(), anyString(), any());
        verifyNoInteractions(events);}
    @Test void sourceFailureClearsPrivateExecutionAndDoesNotWriteApplied(){when(auth.allowed(any(),eq("ROLE_REQUEST_APPROVAL"))).thenReturn(true);assertThrows(IllegalStateException.class,()->service.submit(rule,payload,"unit-key-001",Map.class,()->{throw new IllegalStateException("source failed");}));assertNull(ApprovalExecutionScope.CURRENT.get());var capture=ArgumentCaptor.forClass(ApprovalEvent.class);verify(events).save(capture.capture());assertEquals("AUTO_APPROVAL",capture.getValue().getEventType());}
    @Test void groupScopeNeverMatchesAnotherOrganizationOrMerchantScope() {
        var receipt = new ApprovalRequest();
        receipt.setGroupId("group-a");
        var matching = new CurrentActorContext("GROUP", "user", "member", null, "GROUP_STAFF",
                MembershipDomain.GROUP, null, null, null, 1L, null, null, "realm", "ACTIVE",
                null, null, "group-a", "work", "role");
        var other = new CurrentActorContext("GROUP", "user", "member", null, "GROUP_STAFF",
                MembershipDomain.GROUP, null, null, null, 1L, null, null, "realm", "ACTIVE",
                null, null, "group-b", "work", "role");
        assertTrue(WorkflowSubmission.matches(receipt, matching));
        assertFalse(WorkflowSubmission.matches(receipt, other));
        assertFalse(WorkflowSubmission.matches(receipt, actor));
    }
    @Test void requesterReviewRequiresTheSpecificHandlerPolicyEvenWithApprovalPermission() {
        var receipt = new ApprovalRequest();
        receipt.setMerchantId("m");
        receipt.setCommandType("ROLE_CREATE");
        receipt.setRequesterUserId(actor.subject());
        receipt.setRequesterMembershipId(actor.membershipId());
        receipt.setApprovalPermission("ROLE_REQUEST_APPROVAL");
        receipt.setProposal("proposal");
        when(auth.allowed(actor, "ROLE_REQUEST_APPROVAL")).thenReturn(true);

        assertFalse(service.canReview(receipt, actor));
        when(handler.allowsRequesterReview("proposal", actor)).thenReturn(true);
        assertTrue(service.canReview(receipt, actor));
    }
}
