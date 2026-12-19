package com.posadvance.platform.membership.internal.passwordreset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.net.SocketTimeoutException;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.keycloak.admin.client.Keycloak;
import org.keycloak.admin.client.resource.RealmResource;
import org.keycloak.admin.client.resource.UserResource;
import org.keycloak.admin.client.resource.UsersResource;
import org.keycloak.representations.idm.UserRepresentation;

import jakarta.ws.rs.ProcessingException;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;

class KeycloakPasswordResetAdapterTest {

    private Keycloak keycloak;
    private UserResource user;
    private UserRepresentation representation;

    @BeforeEach
    void setUp() {
        keycloak = mock(Keycloak.class);
        RealmResource realm = mock(RealmResource.class);
        UsersResource users = mock(UsersResource.class);
        user = mock(UserResource.class);
        representation = new UserRepresentation();
        representation.setId("subject-1");
        representation.setEnabled(true);
        representation.setEmail("phuong@example.test");
        representation.setEmailVerified(true);
        when(keycloak.realm("BanHangSo")).thenReturn(realm);
        when(realm.users()).thenReturn(users);
        when(users.get("subject-1")).thenReturn(user);
        when(user.toRepresentation()).thenReturn(representation);
    }

    private KeycloakPasswordResetAdapter adapter() {
        return new KeycloakPasswordResetAdapter(keycloak, "BanHangSo", 43200,
                "system-portal", "https://system.example.test/login",
                "merchant-portal", "https://merchant.example.test/login");
    }

    @Test
    void sendsUpdatePasswordWithLifespanSecondsAndPortalClientThenLogout() {
        KeycloakPasswordResetPort.Result result = adapter().requestPasswordReset(
                "subject-1", "phuong@example.test", KeycloakPasswordResetPort.Portal.SYSTEM);

        // Overload 26.0.10: (clientId, redirectUri, lifespanSeconds, actions).
        verify(user).executeActionsEmail("system-portal",
                "https://system.example.test/login", 43200, List.of("UPDATE_PASSWORD"));
        verify(user).logout();
        assertEquals("ph•••@example.test", result.maskedEmail());
        assertFalse(result.emailMismatch());
        assertTrue(result.emailVerified());
    }

    @Test
    void merchantPortalUsesMerchantClientAndRedirect() {
        adapter().requestPasswordReset(
                "subject-1", "phuong@example.test", KeycloakPasswordResetPort.Portal.MERCHANT);

        verify(user).executeActionsEmail("merchant-portal",
                "https://merchant.example.test/login", 43200, List.of("UPDATE_PASSWORD"));
    }

    @Test
    void blankClientAndRedirectPassedAsNull() {
        KeycloakPasswordResetAdapter adapter = new KeycloakPasswordResetAdapter(
                keycloak, "BanHangSo", 43200, "", "", "", "");

        adapter.requestPasswordReset(
                "subject-1", "phuong@example.test", KeycloakPasswordResetPort.Portal.SYSTEM);

        verify(user).executeActionsEmail(isNull(), isNull(), eq(43200), eq(List.of("UPDATE_PASSWORD")));
    }

    @Test
    void subjectIdMismatchIsPermanentPreSendAndNeverSends() {
        representation.setId("subject-other");

        PasswordResetDispatchException ex = assertThrows(PasswordResetDispatchException.class,
                () -> adapter().requestPasswordReset(
                        "subject-1", "phuong@example.test", KeycloakPasswordResetPort.Portal.SYSTEM));

        assertEquals("KEYCLOAK_SUBJECT_MISMATCH", ex.errorCode());
        assertTrue(ex.permanent());
        assertFalse(ex.ambiguous());
        verify(user, never()).executeActionsEmail(any(), any(), anyInt(), anyList());
        verify(user, never()).logout();
    }

    @Test
    void disabledUserIsPermanentPreSendAndNeverSends() {
        representation.setEnabled(false);

        PasswordResetDispatchException ex = assertThrows(PasswordResetDispatchException.class,
                () -> adapter().requestPasswordReset(
                        "subject-1", "phuong@example.test", KeycloakPasswordResetPort.Portal.SYSTEM));

        assertEquals("KEYCLOAK_USER_DISABLED", ex.errorCode());
        assertTrue(ex.permanent());
        assertFalse(ex.ambiguous());
        verify(user, never()).executeActionsEmail(any(), any(), anyInt(), anyList());
    }

    @Test
    void emptyEmailIsPermanentPreSendAndNeverSends() {
        representation.setEmail("  ");

        PasswordResetDispatchException ex = assertThrows(PasswordResetDispatchException.class,
                () -> adapter().requestPasswordReset(
                        "subject-1", "phuong@example.test", KeycloakPasswordResetPort.Portal.SYSTEM));

        assertEquals("MEMBER_EMAIL_MISSING", ex.errorCode());
        assertTrue(ex.permanent());
        assertFalse(ex.ambiguous());
        verify(user, never()).executeActionsEmail(any(), any(), anyInt(), anyList());
    }

    @Test
    void unverifiedAndMismatchedEmailWarnsButStillSendsToKeycloakEmail() {
        representation.setEmailVerified(false);

        KeycloakPasswordResetPort.Result result = adapter().requestPasswordReset(
                "subject-1", "khac@example.test", KeycloakPasswordResetPort.Portal.SYSTEM);

        assertTrue(result.emailMismatch());
        assertFalse(result.emailVerified());
        assertEquals("ph•••@example.test", result.maskedEmail());
        verify(user).executeActionsEmail(any(), any(), eq(43200), eq(List.of("UPDATE_PASSWORD")));
    }

    @Test
    void getUserHttpErrorsAreDefinitePreSend() {
        assertGetFailure(400, "KEYCLOAK_HTTP_400", true, false);
        assertGetFailure(404, "KEYCLOAK_USER_NOT_FOUND", true, false);
        assertGetFailure(401, "KEYCLOAK_HTTP_401", false, true);
        assertGetFailure(403, "KEYCLOAK_HTTP_403", false, true);
        assertGetFailure(429, "KEYCLOAK_HTTP_429", false, false);
        assertGetFailure(503, "KEYCLOAK_HTTP_503", false, false);
    }

    private void assertGetFailure(int status, String errorCode, boolean permanent, boolean authFailure) {
        setUp();
        when(user.toRepresentation()).thenThrow(
                new WebApplicationException(Response.status(status).build()));

        PasswordResetDispatchException ex = assertThrows(PasswordResetDispatchException.class,
                () -> adapter().requestPasswordReset(
                        "subject-1", "phuong@example.test", KeycloakPasswordResetPort.Portal.SYSTEM));

        assertEquals(errorCode, ex.errorCode());
        assertEquals(permanent, ex.permanent());
        assertEquals(authFailure, ex.authFailure());
        assertFalse(ex.ambiguous());
        verify(user, never()).executeActionsEmail(any(), any(), anyInt(), anyList());
    }

    @Test
    void sendHttpErrorsAreDefiniteNotAmbiguous() {
        assertSendFailure(400, true, false);
        assertSendFailure(404, true, false);
        assertSendFailure(401, false, true);
        assertSendFailure(403, false, true);
        assertSendFailure(429, false, false);
        assertSendFailure(500, false, false);
        assertSendFailure(503, false, false);
    }

    private void assertSendFailure(int status, boolean permanent, boolean authFailure) {
        setUp();
        doThrow(new WebApplicationException(Response.status(status).build()))
                .when(user).executeActionsEmail(any(), any(), anyInt(), anyList());

        PasswordResetDispatchException ex = assertThrows(PasswordResetDispatchException.class,
                () -> adapter().requestPasswordReset(
                        "subject-1", "phuong@example.test", KeycloakPasswordResetPort.Portal.SYSTEM));

        assertEquals("KEYCLOAK_HTTP_" + status, ex.errorCode());
        assertEquals(permanent, ex.permanent());
        assertEquals(authFailure, ex.authFailure());
        // Keycloak đã trả HTTP nên chắc chắn chưa gửi, không mơ hồ.
        assertFalse(ex.ambiguous());
        verify(user, never()).logout();
    }

    @Test
    void sendReadTimeoutIsAmbiguous() {
        doThrow(new ProcessingException(new SocketTimeoutException("read timed out")))
                .when(user).executeActionsEmail(any(), any(), anyInt(), anyList());

        PasswordResetDispatchException ex = assertThrows(PasswordResetDispatchException.class,
                () -> adapter().requestPasswordReset(
                        "subject-1", "phuong@example.test", KeycloakPasswordResetPort.Portal.SYSTEM));

        assertEquals("KEYCLOAK_SEND_AMBIGUOUS", ex.errorCode());
        assertTrue(ex.ambiguous());
        assertFalse(ex.permanent());
        verify(user, never()).logout();
    }

    @Test
    void getReadTimeoutIsDefinitePreSendNotAmbiguous() {
        when(user.toRepresentation()).thenThrow(
                new ProcessingException(new SocketTimeoutException("read timed out")));

        PasswordResetDispatchException ex = assertThrows(PasswordResetDispatchException.class,
                () -> adapter().requestPasswordReset(
                        "subject-1", "phuong@example.test", KeycloakPasswordResetPort.Portal.SYSTEM));

        assertEquals("KEYCLOAK_NETWORK", ex.errorCode());
        assertFalse(ex.ambiguous());
        verify(user, never()).executeActionsEmail(any(), any(), anyInt(), anyList());
    }

    @Test
    void logoutFailureDoesNotFailSuccessfulSend() {
        doThrow(new WebApplicationException(Response.status(503).build()))
                .when(user).logout();

        KeycloakPasswordResetPort.Result result = adapter().requestPasswordReset(
                "subject-1", "phuong@example.test", KeycloakPasswordResetPort.Portal.SYSTEM);

        assertEquals("ph•••@example.test", result.maskedEmail());
        verify(user).executeActionsEmail(any(), any(), eq(43200), eq(List.of("UPDATE_PASSWORD")));
    }

    @Test
    void redirectWithoutClientIsConfigErrorBeforeAnyKeycloakCall() {
        KeycloakPasswordResetAdapter adapter = new KeycloakPasswordResetAdapter(
                keycloak, "BanHangSo", 43200, "", "https://system.example.test/login", "", "");

        PasswordResetDispatchException ex = assertThrows(PasswordResetDispatchException.class,
                () -> adapter.requestPasswordReset(
                        "subject-1", "phuong@example.test", KeycloakPasswordResetPort.Portal.SYSTEM));

        assertEquals("PASSWORD_RESET_REDIRECT_WITHOUT_CLIENT", ex.errorCode());
        assertTrue(ex.permanent());
        assertFalse(ex.ambiguous());
        verify(user, never()).toRepresentation();
    }
}
