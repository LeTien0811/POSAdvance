package com.posadvance.platform.common.spi;

import com.posadvance.platform.common.spi.dto.*;
import java.util.*;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.exception.BusinessException;

public interface StaffRolePort {
        CurrentActorContext requireStaffManagement();

        default CurrentActorContext requireStaffPermission(String permission) {
                throw new BusinessException(
                                "STAFF_ACTION_AUTHORIZATION_UNAVAILABLE",
                                org.springframework.http.HttpStatus.FORBIDDEN);
        }

        void requireStoreAssignment();

        default void revokeTerminatedNativeStoreAssignment(String storeId, String assignmentId) {
                throw new IllegalStateException("NATIVE_TERMINATION_ROLE_WRITER_UNAVAILABLE");
        }

        Map<String, Long> validateInvitationRoles(String merchantId, String inviterMembershipId, Set<String> roles);

        void activateInvitationRoles(String merchantId, String inviterMembershipId, String targetMembershipId,
                        Map<String, Long> versions);

        List<AssignableRoleDto> assignableRoles();

        Map<String, List<MembershipRoleLabelDto>> roleLabels(Collection<String> membershipIds);

        void storeAssignmentAudit(String merchant, String actor, String target, List<String> before, List<String> after,
                        String reason);

        default void revokeEndedMerchantStoreGrants(String command, String merchant, String target,
                        List<String> stores) {
                throw new IllegalStateException("ASSIGNMENT_STORE_GRANT_WRITER_UNAVAILABLE");
        }

        default void revokeTerminatedMerchantAssignment(String merchant, String target) {
                throw new IllegalStateException("ASSIGNMENT_TERMINATION_WRITER_UNAVAILABLE");
        }

        default boolean hasMerchantAssignmentGrantHistory(String merchant, String assignment) {
                return true;
        }

        StaffAuthorizationDto staffAuthorization(String targetMembershipId);

        void invitationChangeAudit(String merchant, String actor, String target, String invitationId, String action,
                        Map<String, Object> before, Map<String, Object> after);

        void invitationAudit(String merchantId, String actorMembershipId, String targetMembershipId,
                        String invitationId,
                        String action, String status);

        void initializeMerchantOwnerRole(
                        String merchantId,
                        String membershipId);

        Map<String, Long> validateStoreInvitationRoles(com.posadvance.platform.common.context.CurrentActorContext actor,
                        String storeId, Set<String> roles);

        void activateStoreInvitationRoles(com.posadvance.platform.common.context.CurrentActorContext actor,
                        String storeId, String target, Map<String, Long> versions);
}
