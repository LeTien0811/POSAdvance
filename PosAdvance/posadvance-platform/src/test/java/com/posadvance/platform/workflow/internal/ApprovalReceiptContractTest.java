package com.posadvance.platform.workflow.internal;

import com.posadvance.platform.workflow.internal.persistence.ApprovalRequest;
import com.posadvance.platform.workflow.internal.persistence.ApprovalRequestRepository;
import org.junit.jupiter.api.*;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import com.posadvance.platform.common.exception.BusinessException;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class ApprovalReceiptContractTest {
    private final ApprovalRequestRepository requests=mock(ApprovalRequestRepository.class);private final ApprovalReceipts receipts=new ApprovalReceipts(requests,new com.fasterxml.jackson.databind.ObjectMapper());
    @BeforeEach void setup(){TransactionSynchronizationManager.setActualTransactionActive(true);}
    @AfterEach void clear(){TransactionSynchronizationManager.setActualTransactionActive(false);ApprovalExecutionScope.CURRENT.remove();}
    private ApprovalRequest approved(){var r=new ApprovalRequest();r.setRequestId("r");r.setCommandType("MERCHANT_INVITATION");r.setMerchantId("m");r.setRequesterMembershipId("inviter");r.setBoundResource("i");r.setProposalHash("hash");r.setStatus("APPLIED");return r;}
    @Test void directGrantWithoutVerifiedWorkflowIsDenied(){assertThrows(BusinessException.class,receipts::requireGrantExecution);}
    @Test void approvedInvitationEntersScopedCapabilityAndAlwaysClearsIt(){when(requests.findById("r")).thenReturn(Optional.of(approved()));var calls=new AtomicInteger();receipts.acceptApprovedInvitation("r","m","inviter","i","hash",()->{receipts.requireGrantExecution();calls.incrementAndGet();});assertEquals(1,calls.get());assertNull(ApprovalExecutionScope.CURRENT.get());}
    @Test void foreignMerchantOrDifferentProposalNeverRunsMutation(){when(requests.findById("r")).thenReturn(Optional.of(approved()));var calls=new AtomicInteger();assertThrows(BusinessException.class,()->receipts.acceptApprovedInvitation("r","foreign","inviter","i","hash",calls::incrementAndGet));assertThrows(BusinessException.class,()->receipts.acceptApprovedInvitation("r","m","inviter","i","changed",calls::incrementAndGet));assertEquals(0,calls.get());}
    @Test void approvedPendingApplyDoesNotActivateInvitation(){var r=approved();r.setStatus("APPROVED_PENDING_APPLY");when(requests.findById("r")).thenReturn(Optional.of(r));assertThrows(BusinessException.class,()->receipts.acceptApprovedInvitation("r","m","inviter","i","hash",()->fail("must not activate")));}
    @Test void nativeFailureDoesNotLeakCapability(){when(requests.findById("r")).thenReturn(Optional.of(approved()));assertThrows(IllegalStateException.class,()->receipts.acceptApprovedInvitation("r","m","inviter","i","hash",()->{throw new IllegalStateException("synthetic failure");}));assertNull(ApprovalExecutionScope.CURRENT.get());}
}
