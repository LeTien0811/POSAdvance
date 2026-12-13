package com.posadvance.platform.group.internal.service;

import com.posadvance.platform.admin.api.SystemGroupAuthorityApi;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.group.internal.entity.Group;
import com.posadvance.platform.group.internal.repository.GroupRepository;
import com.posadvance.platform.membership.api.MemberContextApi;
import jakarta.persistence.EntityManager;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class GroupStatusTransitionTest {
    @Test
    void managerCannotReplaceTheProvenanceOfAnExistingOwnerSuspension() {
        var groups = mock(GroupRepository.class);
        var manager = mock(SystemGroupAuthorityApi.class);
        var jdbc = mock(JdbcTemplate.class);
        var group = Group.builder().groupId("group").status("INACTIVE").suspensionSource("OWNER").version(1L).build();
        var systemId = UUID.randomUUID();
        when(groups.lockById("group")).thenReturn(Optional.of(group));
        when(manager.requireGroupAuthority(systemId, SystemGroupAuthorityApi.STATUS, "group")).thenReturn("system-actor");
        var service = new GroupStatusService(groups, mock(MemberContextApi.class), manager, jdbc,
                mock(EntityManager.class));

        assertThrows(BusinessException.class, () -> service.change("group", "INACTIVE", 1L, "reason", systemId));
        assertEquals("OWNER", group.getSuspensionSource());
        verifyNoInteractions(jdbc);
    }
}
