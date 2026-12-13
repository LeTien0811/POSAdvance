package com.example.IdentityProvisioningService.service;
import com.example.IdentityProvisioningService.dto.*;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
/** Offline source, NOT RUN. No Keycloak client/application context. */
class NativeStoreIdentityProvisioningContractTest {
    private final ProcessedIdentityService processed=mock(ProcessedIdentityService.class);private final KeycloakIdentityClientService keycloak=mock(KeycloakIdentityClientService.class);private final NativeStoreIdentityReconciler reconciler=mock(NativeStoreIdentityReconciler.class);private final NativeStoreIdentityProvisioning service=new NativeStoreIdentityProvisioning(processed,keycloak,reconciler);
    private EventEnvelope envelope(){var e=new EventEnvelope();e.setEventId("e");e.setEventType("NATIVE_STORE_ROLE_ASSIGNMENT_REQUESTED");e.setEventVersion(1);e.setSchemaVersion(1);e.setSourceService("STORE_SERVICE");e.setAggregateType("STORE_MEMBERSHIP");e.setAggregateId("member");e.setAggregateVersion(2L);return e;}
    private NativeStoreRoleAssignment payload(String role){return new NativeStoreRoleAssignment("e","STORE","member","store","00000000-0000-0000-0000-000000000101",2,role);}
    @Test void unconfiguredRealmRemainsBlockedNotProcessed(){service.process(envelope(),payload("STORE_STAFF"));verify(processed).eventStatusBlockedConfiguration("e");verify(processed,never()).eventStatusProcessed(anyString());verify(keycloak,never()).assignRole(anyString(),anyString());}
    @Test void noMerchantStaffFallback(){assertThrows(IllegalArgumentException.class,()->service.process(envelope(),payload("MERCHANT_STAFF")));verifyNoInteractions(keycloak);}
    @Test void activeNativeContractUsesAuthoritativeReconciliation(){when(keycloak.realmRoleConfigured("STORE_STAFF")).thenReturn(true);service.process(envelope(),payload("STORE_STAFF"));verify(reconciler).reconcile("00000000-0000-0000-0000-000000000101");verify(keycloak,never()).assignRole(anyString(),anyString());verify(processed).eventStatusProcessed("e");}
    @Test void duplicateProcessedEventDoesNotCallProvider(){when(processed.hasProcessedEvent(eq("e"),anyList())).thenReturn(true);service.process(envelope(),payload("STORE_STAFF"));verifyNoInteractions(keycloak);}
    @Test void foreignDomainOrVersionMismatchDoesNotCallProvider(){var e=envelope();e.setAggregateVersion(99L);assertThrows(IllegalArgumentException.class,()->service.process(e,payload("STORE_STAFF")));verifyNoInteractions(keycloak);}
}
