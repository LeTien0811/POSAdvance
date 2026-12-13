package com.posadvance.platform.notification.internal;

import com.posadvance.platform.notification.api.*;
import com.posadvance.platform.notification.api.NotificationApi.*;
import com.posadvance.platform.notification.api.MailContracts.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * DEC-01: hủy renewal APPROVED trước APPLIED — thư xếp hàng bị hủy, thư đã gửi
 * không recall được thì đúng một correction, UNKNOWN chờ reconcile.
 * Source only, NOT_RUN: không SMTP/DataSource/application context.
 */
class RenewalCancellationMailTest {
    private final NotificationDeliveryRepository rows = mock(NotificationDeliveryRepository.class);
    private final MailTemplateApi templates = mock(MailTemplateApi.class);
    private final ObjectProvider<NotificationSource> sources = mock(ObjectProvider.class);
    private final MailDeliveryTransport transport = mock(MailDeliveryTransport.class);
    private final NotificationSource adapter = mock(NotificationSource.class);
    private final NotificationDeliveryAuditRepository audit = mock(NotificationDeliveryAuditRepository.class);
    private final NotificationDeliveries service = new NotificationDeliveries(rows, templates, sources, transport,
            new SystemMailLibrary(), mock(StructuredMailRenderer.class),
            mock(com.posadvance.platform.group.api.GroupQueryApi.class), audit,
            mock(jakarta.persistence.EntityManager.class));

    private NotificationDelivery delivery(String id, String status) {
        var d = new NotificationDelivery();
        d.setDeliveryId(id);
        d.setStatus(status);
        d.setSourceKind(SourceKind.WORKING_RENEWAL);
        d.setSourceId("renewal-1");
        d.setSourceRevision("hash-1");
        d.setRecipientKind(RecipientKind.MEMBER);
        d.setRecipientId("member-1");
        d.setTemplateKey(TemplateKey.WORKING_RENEWAL_SIGNATURE);
        d.setMerchantId("merchant-1");
        return d;
    }

    private void stubAdapterWithCorrection() {
        when(sources.orderedStream()).thenAnswer(i -> java.util.stream.Stream.of(adapter));
        when(adapter.kind()).thenReturn(SourceKind.WORKING_RENEWAL);
        var correction = new SendMailCommand(
                new SourceReference(SourceKind.WORKING_RENEWAL, "renewal-1", "CANCELLED:hash-1"),
                new RecipientReference(RecipientKind.MEMBER, "member-1"),
                TemplateKey.WORKING_RENEWAL_CANCELLED, "merchant-1", null);
        when(adapter.correctionCommand(any())).thenReturn(Optional.of(correction));
        when(adapter.resolve(correction)).thenReturn(
                new NotificationSource.Content("synthetic@example.invalid", Map.of(), null));
        when(templates.pin(TemplateKey.WORKING_RENEWAL_CANCELLED, "merchant-1", null, "vi"))
                .thenReturn(new Pin("system:WORKING_RENEWAL_CANCELLED:1", "MINIMAL", 1));
        when(rows.findByCommandKey(anyString())).thenReturn(Optional.empty());
    }

    @Test
    void queuedMailIsCancelledWithoutCorrection() {
        var queued = delivery("d1", "READY");
        when(rows.lockSourceDeliveries(SourceKind.WORKING_RENEWAL, "renewal-1")).thenReturn(List.of(queued));

        var outcome = service.withdrawSourceOutcome(SourceKind.WORKING_RENEWAL, "renewal-1");

        assertEquals(1, outcome.queuedCancelled());
        assertEquals(0, outcome.sentUnrecalled());
        assertEquals("CANCELLED", queued.getStatus());
        verify(rows, never()).save(any());
    }

    @Test
    void sentMailWithoutRecallSupportEnqueuesExactlyOneCorrection() {
        var sent = delivery("d1", "SENT");
        when(rows.lockSourceDeliveries(SourceKind.WORKING_RENEWAL, "renewal-1")).thenReturn(List.of(sent));
        when(transport.recallSupported()).thenReturn(false);
        stubAdapterWithCorrection();

        var outcome = service.withdrawSourceOutcome(SourceKind.WORKING_RENEWAL, "renewal-1");

        assertEquals(1, outcome.sentUnrecalled());
        verify(rows, times(1)).save(argThat(d -> d.getTemplateKey() == TemplateKey.WORKING_RENEWAL_CANCELLED));
        verify(transport, never()).recall(anyString());
    }

    @Test
    void sentMailWithRecallSupportWaitsForProviderConfirmation() {
        var sent = delivery("d1", "SENT");
        when(rows.lockSourceDeliveries(SourceKind.WORKING_RENEWAL, "renewal-1")).thenReturn(List.of(sent));
        when(transport.recallSupported()).thenReturn(true);

        var outcome = service.withdrawSourceOutcome(SourceKind.WORKING_RENEWAL, "renewal-1");

        assertEquals(1, outcome.recallPending());
        assertEquals("RECALL_PENDING", sent.getErrorCode());
        verify(rows, never()).save(any());

        when(rows.lock("d1")).thenReturn(Optional.of(sent));
        service.recallOutcome("d1", true);
        assertEquals("RECALLED_CONFIRMED", sent.getErrorCode());
    }

    @Test
    void unconfirmedRecallFallsBackToCorrection() {
        var sent = delivery("d1", "SENT");
        sent.setErrorCode("RECALL_PENDING");
        sent.setWithdrawnAt(java.time.Instant.now());
        when(rows.lock("d1")).thenReturn(Optional.of(sent));
        stubAdapterWithCorrection();

        service.recallOutcome("d1", false);

        assertEquals("RECALL_NOT_CONFIRMED", sent.getErrorCode());
        verify(rows, times(1)).save(argThat(d -> d.getTemplateKey() == TemplateKey.WORKING_RENEWAL_CANCELLED));
    }

    @Test
    void unknownOutcomeIsReconciledBeforeCorrection() {
        var unknown = delivery("d1", "UNKNOWN");
        when(rows.lockSourceDeliveries(SourceKind.WORKING_RENEWAL, "renewal-1")).thenReturn(List.of(unknown));

        var outcome = service.withdrawSourceOutcome(SourceKind.WORKING_RENEWAL, "renewal-1");

        assertEquals(1, outcome.unknown());
        assertEquals("UNKNOWN", unknown.getStatus());
        verify(rows, never()).save(any());
    }

    @Test
    void unknownResolvedAsSentAfterWithdrawalEnqueuesCorrection() {
        var sending = delivery("d1", "SENDING");
        sending.setLeaseToken("lease");
        sending.setWithdrawnAt(java.time.Instant.now());
        when(rows.lock("d1")).thenReturn(Optional.of(sending));
        stubAdapterWithCorrection();

        service.outcome("d1", "lease", true);

        assertEquals("SENT", sending.getStatus());
        verify(rows, times(1)).save(argThat(d -> d.getTemplateKey() == TemplateKey.WORKING_RENEWAL_CANCELLED));
    }
}
