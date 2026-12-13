package com.posadvance.platform.workflow.api;
import com.posadvance.platform.common.context.CurrentActorContext;
import java.util.*;
/** Source-owned, typed allowlisted replay. Never instantiate classes/methods named by client input. */
public interface ApprovalCommandHandler {
    record Prepared(String merchantId,String storeId,List<CurrentActorContext> targets,List<String> roleIds,List<String> permissionIds,Map<String,String> resourceVersions,List<String> storeScopes,List<String> identityUsers) {
        public Prepared(String merchant,String store,List<CurrentActorContext> targets,List<String> roles,List<String> permissions,Map<String,String> versions){this(merchant,store,targets,roles,permissions,versions,store==null?List.of():List.of(store),List.of());}
        public Prepared(String merchant,String store,List<CurrentActorContext> targets,List<String> roles,List<String> permissions,Map<String,String> versions,List<String> scopes){this(merchant,store,targets,roles,permissions,versions,scopes,List.of());}
    }
    Set<String> types();

    default boolean groupScoped() { return false; }

    default boolean groupScoped(String arguments) { return groupScoped(); }

    default boolean allowsRequesterReview(String arguments, CurrentActorContext requester) { return false; }

    default boolean requiresManualReview() { return false; }

    default boolean eligibleReviewer(String canonicalArguments, CurrentActorContext reviewer) { return true; }

    default boolean sourceOwnsWithdrawal() { return false; }

    default boolean sourceWithdrawn(String canonicalArguments) { return false; }

    default boolean supportsCorrection() { return false; }

    default void onReturnedForCorrection(String canonicalArguments, String reviewerMembershipId, String reason) {
        throw new UnsupportedOperationException("APPROVAL_CORRECTION_UNSUPPORTED");
    }

    default void onRejected(String canonicalArguments, String reviewerMembershipId, String reason) {}

    Prepared prepare(String type,String canonicalArguments,CurrentActorContext requester);
    Object replay(String type,String canonicalArguments);
}
