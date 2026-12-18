package com.posadvance.platform.membership.internal.namechange;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.keycloak.admin.client.Keycloak;
import org.keycloak.admin.client.resource.RealmResource;
import org.keycloak.admin.client.resource.UserResource;
import org.keycloak.admin.client.resource.UsersResource;
import org.keycloak.representations.idm.UserRepresentation;
import org.mockito.ArgumentCaptor;

import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;

class KeycloakNameUpdateAdapterTest {

    @Test
    void onlyNameFieldsChangeAndCredentialsCleared() {
        Keycloak keycloak = mock(Keycloak.class);
        RealmResource realm = mock(RealmResource.class);
        UsersResource users = mock(UsersResource.class);
        UserResource user = mock(UserResource.class);
        UserRepresentation representation = new UserRepresentation();
        representation.setId("subject-1");
        representation.setUsername("member1");
        representation.setEmail("member1@example.test");
        representation.setEnabled(true);
        representation.setFirstName("Cu");
        representation.setLastName("Nguyen");
        when(keycloak.realm("BanHangSo")).thenReturn(realm);
        when(realm.users()).thenReturn(users);
        when(users.get("subject-1")).thenReturn(user);
        when(user.toRepresentation()).thenReturn(representation);

        new KeycloakNameUpdateAdapter(keycloak, "BanHangSo").updateName("subject-1", "Moi", "Tran");

        ArgumentCaptor<UserRepresentation> captor = ArgumentCaptor.forClass(UserRepresentation.class);
        verify(user).update(captor.capture());
        assertEquals("Moi", captor.getValue().getFirstName());
        assertEquals("Tran", captor.getValue().getLastName());
        assertEquals("member1", captor.getValue().getUsername());
        assertEquals("member1@example.test", captor.getValue().getEmail());
        assertTrue(captor.getValue().isEnabled());
        assertNull(captor.getValue().getCredentials());
    }

    @Test
    void classificationFollowsOwnerReview() {
        assertInstanceOf(PermanentNameSyncException.class, classify(400));
        assertInstanceOf(PermanentNameSyncException.class, classify(404));

        TransientNameSyncException unauthorized = assertInstanceOf(
                TransientNameSyncException.class, classify(401));
        assertTrue(unauthorized.authFailure());
        TransientNameSyncException forbidden = assertInstanceOf(
                TransientNameSyncException.class, classify(403));
        assertTrue(forbidden.authFailure());

        TransientNameSyncException server = assertInstanceOf(
                TransientNameSyncException.class, classify(503));
        assertFalse(server.authFailure());
        assertInstanceOf(TransientNameSyncException.class, classify(409));
    }

    private RuntimeException classify(int status) {
        return KeycloakNameUpdateAdapter.classify(
                new WebApplicationException(Response.status(status).build()));
    }
}
