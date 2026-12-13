package com.posadvance.platform.workflow.internal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.junit.jupiter.api.Assertions.*;

/**
 * PREPARED ABSTRACT CONTRACT / NOT RUN. No connector, URL, DataSource or self-approved environment.
 * A future reviewed fixture must subclass this with the existing guarded launcher, independent
 * EntityManagers and real production service proxies. race() must commit/rollback two actual
 * transactions, set authoritative actors, hold a source lock at a barrier, then query stored rows.
 * No mock Outcome implementation may be used as integration evidence.
 */
abstract class SharedServicesPostgresConcurrencyContract {
    enum Scenario { SAME_KEY, DIFFERENT_PAYLOAD, REQUESTER_REVOKE, APPROVER_REVOKE, MEMBERSHIP_INACTIVE,
        BINDING_REVOKE, ROLE_VERSION_CHANGE, DUPLICATE_TASK_AFTER_COMMIT, ACCEPT_TWICE, SOURCE_ROLLBACK, UNCERTAIN_MAIL }
    record StoredOutcome(int sourceMutations,int appliedReceipts,int activeNativeMemberships,int merchantMembershipsCreated,
        int sourceOutboxRows,int writesOutsideScope,boolean staleRejected,boolean duplicateResultStable,int smtpAttempts,boolean deliveryUnknown){}
    protected abstract StoredOutcome race(Scenario scenario,boolean competingWriterWins) throws Exception;
    private void isolated(StoredOutcome o){assertEquals(0,o.writesOutsideScope());}
    @ParameterizedTest @ValueSource(booleans={true,false}) void sameKeyHasOneMutationAndReceipt(boolean wins)throws Exception{var o=race(Scenario.SAME_KEY,wins);isolated(o);assertEquals(1,o.sourceMutations());assertEquals(1,o.appliedReceipts());assertTrue(o.duplicateResultStable());}
    @ParameterizedTest @ValueSource(booleans={true,false}) void differentPayloadNeverProducesSecondGrant(boolean wins)throws Exception{var o=race(Scenario.DIFFERENT_PAYLOAD,wins);isolated(o);assertEquals(1,o.sourceMutations());assertEquals(1,o.appliedReceipts());assertTrue(o.staleRejected());}
    private void revoke(Scenario s,boolean wins)throws Exception{var o=race(s,wins);isolated(o);assertEquals(wins?0:1,o.sourceMutations());assertEquals(wins?0:1,o.appliedReceipts());if(wins)assertTrue(o.staleRejected());}
    @ParameterizedTest @ValueSource(booleans={true,false}) void requesterRevocationIsSerialized(boolean wins)throws Exception{revoke(Scenario.REQUESTER_REVOKE,wins);}
    @ParameterizedTest @ValueSource(booleans={true,false}) void approverRevocationIsSerialized(boolean wins)throws Exception{revoke(Scenario.APPROVER_REVOKE,wins);}
    @ParameterizedTest @ValueSource(booleans={true,false}) void membershipDeactivationIsSerialized(boolean wins)throws Exception{revoke(Scenario.MEMBERSHIP_INACTIVE,wins);}
    @ParameterizedTest @ValueSource(booleans={true,false}) void bindingRevocationIsSerialized(boolean wins)throws Exception{revoke(Scenario.BINDING_REVOKE,wins);}
    @ParameterizedTest @ValueSource(booleans={true,false}) void roleVersionCannotBeReplayedStale(boolean wins)throws Exception{revoke(Scenario.ROLE_VERSION_CHANGE,wins);}
    @Test void repeatedTaskAfterCommitReturnsOneReceipt()throws Exception{var o=race(Scenario.DUPLICATE_TASK_AFTER_COMMIT,true);isolated(o);assertEquals(1,o.sourceMutations());assertEquals(1,o.appliedReceipts());assertTrue(o.duplicateResultStable());}
    @ParameterizedTest @ValueSource(booleans={true,false}) void invitationAcceptHasOneNativeMemberAndNoFakeMerchant(boolean wins)throws Exception{var o=race(Scenario.ACCEPT_TWICE,wins);isolated(o);assertEquals(1,o.activeNativeMemberships());assertEquals(0,o.merchantMembershipsCreated());assertEquals(1,o.sourceOutboxRows());}
    @Test void sourceExceptionRollsBackReceiptAndOutbox()throws Exception{var o=race(Scenario.SOURCE_ROLLBACK,true);isolated(o);assertEquals(0,o.sourceMutations());assertEquals(0,o.appliedReceipts());assertEquals(0,o.sourceOutboxRows());}
    @Test void ambiguousSmtpDoesNotRetryTransport()throws Exception{var o=race(Scenario.UNCERTAIN_MAIL,true);isolated(o);assertEquals(1,o.smtpAttempts());assertTrue(o.deliveryUnknown());}
}
