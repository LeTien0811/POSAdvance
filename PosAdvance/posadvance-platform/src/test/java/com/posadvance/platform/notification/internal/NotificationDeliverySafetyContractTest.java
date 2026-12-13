package com.posadvance.platform.notification.internal;
import com.posadvance.platform.notification.api.*;
import com.posadvance.platform.notification.api.NotificationApi.*;
import com.posadvance.platform.notification.api.MailContracts.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.ObjectProvider;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
/** Source only; does not create SMTP, DataSource, Kafka or an application context. */
class NotificationDeliverySafetyContractTest {
    private final NotificationDeliveryRepository rows=mock(NotificationDeliveryRepository.class);private final MailTemplateApi templates=mock(MailTemplateApi.class);private final ObjectProvider<NotificationSource> sources=mock(ObjectProvider.class);private final MailDeliveryTransport transport=mock(MailDeliveryTransport.class);private final NotificationSource adapter=mock(NotificationSource.class);private final NotificationDeliveryAuditRepository audit=mock(NotificationDeliveryAuditRepository.class);
    private final NotificationDeliveries service=new NotificationDeliveries(rows,templates,sources,transport,new SystemMailLibrary(),mock(StructuredMailRenderer.class),mock(com.posadvance.platform.group.api.GroupQueryApi.class),audit,mock(jakarta.persistence.EntityManager.class));
    @Test void expiredSendingLeaseBecomesUnknownWithoutSecondSend(){var d=new NotificationDelivery();d.setDeliveryId("d");d.setStatus("SENDING");d.setLeaseUntil(Instant.now().minusSeconds(1));when(rows.lock("d")).thenReturn(Optional.of(d));assertTrue(service.prepare("d").isEmpty());assertEquals("UNKNOWN",d.getStatus());verifyNoInteractions(transport,templates);}
    @Test void ambiguousOutcomeIsNeverAReadyRetry(){var d=new NotificationDelivery();d.setStatus("SENDING");d.setLeaseToken("lease");when(rows.lock("d")).thenReturn(Optional.of(d));service.outcome("d","lease",false);assertEquals("UNKNOWN",d.getStatus());assertNull(d.getSentAt());}
    @Test void staleLeaseCannotMarkMailSent(){var d=new NotificationDelivery();d.setStatus("SENDING");d.setLeaseToken("new");when(rows.lock("d")).thenReturn(Optional.of(d));service.outcome("d","old",true);assertEquals("SENDING",d.getStatus());assertNull(d.getSentAt());verifyNoInteractions(audit);}
    @Test void duplicateCommandReusesPinnedDelivery(){var c=new SendMailCommand(new SourceReference(SourceKind.STORE_INVITATION,"invitation","generation"),new RecipientReference(RecipientKind.INVITEE,"invitation"),TemplateKey.STORE_INVITATION,"merchant","store");when(sources.orderedStream()).thenAnswer(i->java.util.stream.Stream.of(adapter));when(adapter.kind()).thenReturn(SourceKind.STORE_INVITATION);when(adapter.resolve(c)).thenReturn(new NotificationSource.Content("synthetic@example.invalid",Map.of(),null));var prior=new NotificationDelivery();prior.setDeliveryId("original");when(rows.findByCommandKey(anyString())).thenReturn(Optional.of(prior));assertEquals("original",service.enqueue(c));verifyNoInteractions(templates);verify(rows,never()).save(any());}
    @Test void absentSourceAdapterCannotCreateDelivery(){when(sources.orderedStream()).thenAnswer(i->java.util.stream.Stream.empty());var c=new SendMailCommand(new SourceReference(SourceKind.APPROVAL,"r","APPLIED"),new RecipientReference(RecipientKind.REQUESTER,"STORE:m"),TemplateKey.APPROVAL_RESULT,"merchant","store");assertThrows(IllegalStateException.class,()->service.enqueue(c));verify(rows,never()).save(any());}
    @Test void withdrawnLeaseDoesNotReachTransport() {
        var delivery = new NotificationDelivery();
        delivery.setDeliveryId("delivery");
        delivery.setStatus("SENDING");
        delivery.setLeaseToken("lease");
        delivery.setLeaseUntil(Instant.now().plusSeconds(60));
        delivery.setWithdrawnAt(Instant.now());
        when(rows.lock("delivery")).thenReturn(Optional.of(delivery));
        assertFalse(service.beginTransport("delivery", "lease"));
        assertEquals("CANCELLED", delivery.getStatus());
        verifyNoInteractions(transport);
    }
    @Test void deliveryConfirmedAfterWithdrawalKeepsEvidenceOfBothEvents() {
        var delivery = new NotificationDelivery();
        delivery.setDeliveryId("delivery");
        delivery.setStatus("SENDING");
        delivery.setLeaseToken("lease");
        delivery.setWithdrawnAt(Instant.now());
        when(rows.lock("delivery")).thenReturn(Optional.of(delivery));

        service.outcome("delivery", "lease", true);

        assertEquals("SENT", delivery.getStatus());
        assertNotNull(delivery.getWithdrawnAt());
        verify(audit).save(argThat(event -> "SENT".equals(event.getAction())));
        verify(audit).save(argThat(event -> "WITHDRAWN_AFTER_SEND_NO_RECALL".equals(event.getAction())));
    }
}
