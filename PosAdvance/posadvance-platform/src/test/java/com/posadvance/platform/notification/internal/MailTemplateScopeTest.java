package com.posadvance.platform.notification.internal;

import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.authorization.api.dto.authorization.AuthorizationDecisionDto;
import com.posadvance.platform.authorization.api.workspace.WorkspaceAccessApi;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import com.posadvance.platform.notification.api.MailContracts.Clone;
import com.posadvance.platform.notification.api.MailContracts.TemplateKey;
import com.posadvance.platform.notification.api.MailPermissions;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class MailTemplateScopeTest {
    private final MailTemplateRepository templates = mock(MailTemplateRepository.class);
    private final MailVersionRepository versions = mock(MailVersionRepository.class);
    private final MailAuditRepository audit = mock(MailAuditRepository.class);
    private final CurrentActorContextProvider actors = mock(CurrentActorContextProvider.class);
    private final AuthorizationApi auth = mock(AuthorizationApi.class);
    private final WorkspaceAccessApi workspace = mock(WorkspaceAccessApi.class);
    private final OrganizationBranchApi branches = mock(OrganizationBranchApi.class);
    private final SystemMailLibrary library = new SystemMailLibrary();
    private final MailTemplateService service = new MailTemplateService(templates, versions, audit, library,
            new StructuredMailRenderer(library), actors, auth, workspace, branches, mock(EntityManager.class));
    private final CurrentActorContext actor = new CurrentActorContext("MERCHANT", "user", "member", "m", "MERCHANT_STAFF",
            MembershipDomain.MERCHANT, null, null, null, 1L, null, null, "realm", "ACTIVE",
            null, null, null, "work", "role");
    private final TemplateKey key = TemplateKey.MERCHANT_INVITATION;

    private Clone request(String store) {
        return new Clone(key, library.id(key), store, "vi", "test-key");
    }

    @Test void missingPermissionDoesNotWriteDraft() {
        when(actors.current()).thenReturn(actor);
        assertThrows(BusinessException.class, () -> service.cloneTemplate(request(null)));
        verifyNoInteractions(templates, versions, audit);
    }

    @Test void storeAccessWithoutActionPermissionDoesNotGrantManagement() {
        when(actors.current()).thenReturn(actor);
        when(workspace.canViewStore(actor, "s")).thenReturn(true);
        assertThrows(BusinessException.class, () -> service.cloneTemplate(request("s")));
        verifyNoInteractions(templates, versions, audit);
    }

    @Test void actionPermissionWithoutStoreAccessFails() {
        when(actors.current()).thenReturn(actor);
        when(auth.author(MailPermissions.MANAGEMENT, "MAIL_TEMPLATE", null, "s", "user"))
                .thenReturn(AuthorizationDecisionDto.permit("m", "member", "MERCHANT_STAFF"));
        assertThrows(BusinessException.class, () -> service.cloneTemplate(request("s")));
        verifyNoInteractions(templates, versions, audit);
    }

    @Test void missingStoreOverrideFallsBackToMerchantThenSystem() {
        when(branches.findActiveStoreBranch("s"))
                .thenReturn(Optional.of(new OrganizationBranchApi.Branch(null, "m", "s")));
        assertEquals(library.id(key), service.pin(key, "m", "s", "vi").versionId());
    }

    @Test void invalidBindingDoesNotFallBackToSystem() {
        assertThrows(BusinessException.class, () -> service.pin(key, "m", "foreign-store", "vi"));
        verifyNoInteractions(templates, versions);
    }

    @Test void conflictingOverridesDoNotFallBack() {
        when(branches.findActiveMerchantBranch("m"))
                .thenReturn(Optional.of(new OrganizationBranchApi.Branch(null, "m", null)));
        var first = new MailTemplate();
        first.setActiveVersionId("v1");
        var second = new MailTemplate();
        second.setActiveVersionId("v2");
        when(templates.findByMerchantIdAndStoreIdAndTemplateKeyAndLocaleAndRetiredFalse("m", null, key, "vi"))
                .thenReturn(List.of(first, second));
        assertThrows(BusinessException.class, () -> service.pin(key, "m", null, "vi"));
    }
}
