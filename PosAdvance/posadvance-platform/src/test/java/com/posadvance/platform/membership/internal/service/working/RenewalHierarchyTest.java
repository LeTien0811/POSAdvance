package com.posadvance.platform.membership.internal.service.working;

import com.posadvance.platform.authorization.api.role.BusinessRoleQueryApi;
import com.posadvance.platform.membership.internal.entity.MemberWorkingContext;
import com.posadvance.platform.membership.internal.repository.working.MemberWorkingContextRepository;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RenewalHierarchyTest {
    @Mock MemberWorkingContextRepository workings;
    @Mock BusinessRoleQueryApi roles;
    @InjectMocks WorkingRenewalService service;

    @Test
    void superiorManagementAssignmentStillCountsWithoutAnAuthorizedActor() {
        var today = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));
        var superior = MemberWorkingContext.builder().memberType("STAFF").roleId("manager")
                .workingStart(today.minusDays(3)).workingEnd(today.plusDays(3))
                .timeZoneId("Asia/Ho_Chi_Minh").build();
        when(workings.findByWorkingScopeAndWorkingSpaceIdAndWorkingStatus("MERCHANT", "parent", "WORKING"))
                .thenReturn(List.of(superior));
        when(roles.hasManagementResponsibility("manager", WorkingRenewalService.MANAGE, WorkingRenewalService.APPROVE))
                .thenReturn(true);

        assertTrue(service.hasHigherManager("MERCHANT", "parent"));
    }

    @Test
    void superiorWithExpiredWorkingTermDoesNotCount() {
        var today = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));
        var expired = MemberWorkingContext.builder().memberType("STAFF").roleId("manager")
                .workingStart(today.minusDays(3)).workingEnd(today)
                .timeZoneId("Asia/Ho_Chi_Minh").build();
        when(workings.findByWorkingScopeAndWorkingSpaceIdAndWorkingStatus("MERCHANT", "parent", "WORKING"))
                .thenReturn(List.of(expired));

        assertFalse(service.hasHigherManager("MERCHANT", "parent"));
    }
}
