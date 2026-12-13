package com.posadvance.platform.notification.internal;

import com.posadvance.platform.notification.api.MailContracts.Rendered;
import com.posadvance.platform.notification.api.MailDeliveryTransport;
import jakarta.mail.MessagingException;
import java.nio.charset.StandardCharsets;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailPreparationException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Component
class SmtpMailDeliveryTransport implements MailDeliveryTransport {
    private final ObjectProvider<JavaMailSender> senders;
    private final String from;

    SmtpMailDeliveryTransport(ObjectProvider<JavaMailSender> senders,
            @Value("${staff.invitation.mail-from:}") String from) {
        this.senders = senders;
        this.from = from;
    }

    @Override
    public boolean configured() {
        return senders.getIfAvailable() != null && from != null && !from.isBlank();
    }

    @Override
    public void send(String recipient, Rendered rendered) {
        JavaMailSender sender = senders.getIfAvailable();
        if (sender == null || !configured()) {
            throw new IllegalStateException("SMTP_NOT_CONFIGURED");
        }
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("SMTP_INSIDE_TRANSACTION_FORBIDDEN");
        }
        try {
            var message = sender.createMimeMessage();
            var helper = new MimeMessageHelper(message, true, StandardCharsets.UTF_8.name());
            helper.setFrom(from);
            helper.setTo(recipient);
            helper.setSubject(rendered.subject());
            helper.setText(rendered.plainText(), rendered.html());
            sender.send(message);
        } catch (MessagingException ex) {
            throw new MailPreparationException("MAIL_PREPARATION_FAILED", ex);
        }
    }
}
