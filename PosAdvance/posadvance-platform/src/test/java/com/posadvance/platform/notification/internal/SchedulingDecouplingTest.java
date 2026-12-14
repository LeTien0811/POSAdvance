package com.posadvance.platform.notification.internal;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.posadvance.platform.common.config.SchedulingConfig;
import com.posadvance.platform.merchant.internal.outbox.GroupIamProjectionIntake;
import com.posadvance.platform.merchant.internal.outbox.MerchantOutboxPublisher;
import com.posadvance.platform.merchant.internal.repository.MerchantOutboxEventsRepository;
import com.posadvance.platform.merchant.internal.service.event.MerchantOutboxEventStatusService;
import com.posadvance.platform.notification.api.MailContracts.Rendered;
import com.posadvance.platform.notification.api.MailContracts.TemplateKey;
import com.posadvance.platform.notification.api.MailDeliveryTransport;
import com.posadvance.platform.notification.api.MailTemplateApi;
import com.posadvance.platform.notification.api.NotificationApi.RecipientKind;
import com.posadvance.platform.notification.api.NotificationApi.SourceKind;
import com.posadvance.platform.notification.api.NotificationSource;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.config.ScheduledTaskHolder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Kiểm thử hồi quy cho BUG-IAM-008:
 * - Tách @EnableScheduling sang SchedulingConfig độc lập với MerchantOutboxPublisher.
 * - Xác minh 4 tổ hợp cờ outbox.publisher.enabled x notification.delivery.enabled.
 * - Bảo đảm không đăng ký trùng scheduler và không vô tình bật worker ngoài phạm vi.
 * - Xác minh READY được xử lý, CANCELLED không gửi và nguồn hết hạn/thu hồi bị chặn trước khi gửi SMTP.
 */
class SchedulingDecouplingTest {

    private ApplicationContextRunner baseRunner(NotificationDeliveries deliveries, MailDeliveryTransport transport) {
        return new ApplicationContextRunner()
                .withUserConfiguration(
                        SchedulingConfig.class,
                        MerchantOutboxPublisher.class,
                        NotificationWorker.class,
                        GroupIamProjectionIntake.class)
                .withBean(NotificationDeliveries.class, () -> deliveries)
                .withBean(MailDeliveryTransport.class, () -> transport)
                .withBean(MerchantOutboxEventsRepository.class, () -> mock(MerchantOutboxEventsRepository.class))
                .withBean(MerchantOutboxEventStatusService.class, () -> mock(MerchantOutboxEventStatusService.class))
                .withBean(ObjectMapper.class, ObjectMapper::new)
                .withBean(JdbcTemplate.class, () -> mock(JdbcTemplate.class));
    }

    private long countScheduledTasksFor(org.springframework.context.ApplicationContext ctx, Class<?> targetClass,
            String methodName) {
        String expected = targetClass.getName() + "." + methodName;
        return ctx.getBeansOfType(ScheduledTaskHolder.class).values().stream()
                .flatMap(holder -> holder.getScheduledTasks().stream())
                .filter(task -> task.toString().contains(expected))
                .count();
    }

    @Test
    void combination1_outboxOff_notificationOff_registersNoWorkerTasks() {
        var deliveries = mock(NotificationDeliveries.class);
        var transport = mock(MailDeliveryTransport.class);
        baseRunner(deliveries, transport)
                .withPropertyValues(
                        "outbox.publisher.enabled=false",
                        "notification.delivery.enabled=false")
                .run(ctx -> {
                    assertEquals(1, ctx.getBeansOfType(ScheduledTaskHolder.class).size());
                    assertTrue(ctx.getBeansOfType(MerchantOutboxPublisher.class).isEmpty());
                    assertTrue(ctx.getBeansOfType(NotificationWorker.class).isEmpty());
                    assertTrue(ctx.getBeansOfType(GroupIamProjectionIntake.class).isEmpty());
                    assertEquals(0L, countScheduledTasksFor(ctx, MerchantOutboxPublisher.class, "publish"));
                    assertEquals(0L, countScheduledTasksFor(ctx, NotificationWorker.class, "deliver"));
                });
    }

    @Test
    void combination2_outboxOff_notificationOn_schedulesAndExecutesNotificationWorkerIndependently() {
        var deliveries = mock(NotificationDeliveries.class);
        var transport = mock(MailDeliveryTransport.class);
        var invoked = new CountDownLatch(1);
        when(deliveries.due()).thenAnswer(inv -> {
            invoked.countDown();
            return List.of();
        });
        when(transport.recallSupported()).thenReturn(false);

        baseRunner(deliveries, transport)
                .withPropertyValues(
                        "outbox.publisher.enabled=false",
                        "notification.delivery.enabled=true",
                        "notification.delivery.delay-ms=50")
                .run(ctx -> {
                    assertEquals(1, ctx.getBeansOfType(ScheduledTaskHolder.class).size());
                    assertTrue(ctx.getBeansOfType(MerchantOutboxPublisher.class).isEmpty());
                    assertEquals(1, ctx.getBeansOfType(NotificationWorker.class).size());
                    assertTrue(ctx.getBeansOfType(GroupIamProjectionIntake.class).isEmpty());
                    assertEquals(0L, countScheduledTasksFor(ctx, MerchantOutboxPublisher.class, "publish"));
                    assertEquals(1L, countScheduledTasksFor(ctx, NotificationWorker.class, "deliver"));
                    // Chứng minh scheduler của Spring thực sự gọi NotificationWorker.deliver() khi Outbox OFF
                    assertTrue(invoked.await(3, TimeUnit.SECONDS),
                            "NotificationWorker.deliver() phải được Spring scheduler chạy khi outbox.publisher.enabled=false");
                });
    }

    @Test
    void combination3_outboxOn_notificationOff_schedulesOnlyOutboxPublisher() {
        var deliveries = mock(NotificationDeliveries.class);
        var transport = mock(MailDeliveryTransport.class);
        baseRunner(deliveries, transport)
                .withPropertyValues(
                        "outbox.publisher.enabled=true",
                        "outbox.publisher.delay-ms=60000",
                        "notification.delivery.enabled=false")
                .run(ctx -> {
                    assertEquals(1, ctx.getBeansOfType(ScheduledTaskHolder.class).size());
                    assertEquals(1, ctx.getBeansOfType(MerchantOutboxPublisher.class).size());
                    assertTrue(ctx.getBeansOfType(NotificationWorker.class).isEmpty());
                    assertTrue(ctx.getBeansOfType(GroupIamProjectionIntake.class).isEmpty());
                    assertEquals(1L, countScheduledTasksFor(ctx, MerchantOutboxPublisher.class, "publish"));
                    assertEquals(0L, countScheduledTasksFor(ctx, NotificationWorker.class, "deliver"));
                });
    }

    @Test
    void combination4_outboxOn_notificationOn_schedulesBothOnceWithoutDuplicates() {
        var deliveries = mock(NotificationDeliveries.class);
        var transport = mock(MailDeliveryTransport.class);
        when(deliveries.due()).thenReturn(List.of());
        when(transport.recallSupported()).thenReturn(false);

        baseRunner(deliveries, transport)
                .withPropertyValues(
                        "outbox.publisher.enabled=true",
                        "outbox.publisher.delay-ms=60000",
                        "notification.delivery.enabled=true",
                        "notification.delivery.delay-ms=60000")
                .run(ctx -> {
                    assertEquals(1, ctx.getBeansOfType(ScheduledTaskHolder.class).size());
                    assertEquals(1, ctx.getBeansOfType(MerchantOutboxPublisher.class).size());
                    assertEquals(1, ctx.getBeansOfType(NotificationWorker.class).size());
                    assertTrue(ctx.getBeansOfType(GroupIamProjectionIntake.class).isEmpty());
                    assertEquals(1L, countScheduledTasksFor(ctx, MerchantOutboxPublisher.class, "publish"));
                    assertEquals(1L, countScheduledTasksFor(ctx, NotificationWorker.class, "deliver"));
                });
    }

    @Test
    @SuppressWarnings("unchecked")
    void readyDelivered_cancelledSkipped_expiredOrRevokedBlockedBeforeTransport() {
        var rows = mock(NotificationDeliveryRepository.class);
        var templates = mock(MailTemplateApi.class);
        var sources = (ObjectProvider<NotificationSource>) mock(ObjectProvider.class);
        var adapter = mock(NotificationSource.class);
        var transport = mock(MailDeliveryTransport.class);
        var audit = mock(NotificationDeliveryAuditRepository.class);
        var service = new NotificationDeliveries(
                rows, templates, sources, transport, new SystemMailLibrary(),
                mock(StructuredMailRenderer.class), mock(com.posadvance.platform.group.api.GroupQueryApi.class),
                audit, mock(EntityManager.class));
        var worker = new NotificationWorker(service, transport);

        when(transport.configured()).thenReturn(true);
        when(transport.recallSupported()).thenReturn(false);
        when(sources.orderedStream()).thenAnswer(inv -> Stream.of(adapter));
        when(adapter.kind()).thenReturn(SourceKind.STORE_INVITATION);

        // 1. READY hợp lệ -> chuyển SENDING -> SENT và gọi transport.send đúng 1 lần
        var ready = new NotificationDelivery();
        ready.setDeliveryId("d-ready");
        ready.setSourceKind(SourceKind.STORE_INVITATION);
        ready.setSourceId("inv-valid");
        ready.setSourceRevision("1");
        ready.setRecipientKind(RecipientKind.INVITEE);
        ready.setRecipientId("inv-valid");
        ready.setTemplateKey(TemplateKey.STORE_INVITATION);
        ready.setMerchantId("m-1");
        ready.setStoreId("s-1");
        ready.setStatus("READY");
        ready.setAttempts(0);
        ready.setNextAttempt(Instant.now().minusSeconds(5));

        when(rows.findDue(any(), any())).thenReturn(List.of(ready));
        when(rows.lock("d-ready")).thenReturn(Optional.of(ready));
        when(adapter.resolve(any())).thenReturn(
                new NotificationSource.Content("staff@example.test", Map.of("name", "Staff"), "http://localhost:4200/invite"));
        var rendered = new Rendered("Lời mời", "<p>Invite</p>", "Invite");
        when(templates.render(any(), any(), anyString(), anyString(), any(), anyString())).thenReturn(rendered);

        worker.deliver();

        assertEquals("SENT", ready.getStatus());
        assertEquals(1, ready.getAttempts());
        assertNotNull(ready.getSentAt());
        verify(transport, times(1)).send("staff@example.test", rendered);

        // 2. CANCELLED (đã thu hồi) -> không prepare và không gửi SMTP
        var cancelled = new NotificationDelivery();
        cancelled.setDeliveryId("d-cancelled");
        cancelled.setStatus("CANCELLED");
        cancelled.setWithdrawnAt(Instant.now());
        cancelled.setNextAttempt(Instant.now().minusSeconds(5));
        when(rows.lock("d-cancelled")).thenReturn(Optional.of(cancelled));
        assertFalse(service.prepare("d-cancelled").isPresent());
        verify(transport, times(1)).send(anyString(), any());

        // 3. Lời mời hết hạn / thu hồi khi revalidation -> BLOCKED_SOURCE, không gửi SMTP
        var expired = new NotificationDelivery();
        expired.setDeliveryId("d-expired");
        expired.setSourceKind(SourceKind.STORE_INVITATION);
        expired.setSourceId("inv-expired");
        expired.setSourceRevision("1");
        expired.setRecipientKind(RecipientKind.INVITEE);
        expired.setRecipientId("inv-expired");
        expired.setTemplateKey(TemplateKey.STORE_INVITATION);
        expired.setMerchantId("m-1");
        expired.setStoreId("s-1");
        expired.setStatus("READY");
        expired.setAttempts(0);
        expired.setNextAttempt(Instant.now().minusSeconds(5));
        when(rows.lock("d-expired")).thenReturn(Optional.of(expired));
        when(adapter.resolve(any())).thenThrow(new IllegalStateException("INVITATION_EXPIRED_OR_REVOKED"));

        assertFalse(service.prepare("d-expired").isPresent());
        assertEquals("BLOCKED_SOURCE", expired.getStatus());
        assertEquals("SOURCE_REVALIDATION_REQUIRED", expired.getErrorCode());
        verify(transport, never()).send("expired@example.test", rendered);
        verify(transport, times(1)).send(anyString(), any());
    }
}
