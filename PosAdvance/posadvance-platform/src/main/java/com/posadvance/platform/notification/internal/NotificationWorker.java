package com.posadvance.platform.notification.internal;

import com.posadvance.platform.notification.api.MailDeliveryTransport;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

/**
 * Single existing SMTP transport; an ambiguous send is never automatically
 * retried.
 */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "notification.delivery.enabled", havingValue = "true")
class NotificationWorker {
    private final NotificationDeliveries deliveries;
    private final MailDeliveryTransport transport;

    @Scheduled(fixedDelayString = "${notification.delivery.delay-ms:5000}")
    public void deliver() {
        for (var id : deliveries.due())
            deliveries.prepare(id).ifPresent(mail -> {
                if (!deliveries.beginTransport(mail.id(), mail.lease()))
                    return;
                boolean sent;
                try {
                    transport.send(mail.recipient(), mail.rendered());
                    sent = true;
                } catch (RuntimeException ex) {
                    sent = false;
                }
                deliveries.outcome(mail.id(), mail.lease(), sent);
            });
        // Recall gọi provider ngoài transaction; chỉ xác nhận của provider mới tính là
        // đã thu hồi.
        if (transport.recallSupported())
            for (var id : deliveries.dueRecall()) {
                boolean confirmed;
                try {
                    confirmed = transport.recall(id);
                } catch (RuntimeException ex) {
                    confirmed = false;
                }
                deliveries.recallOutcome(id, confirmed);
            }
    }
}
