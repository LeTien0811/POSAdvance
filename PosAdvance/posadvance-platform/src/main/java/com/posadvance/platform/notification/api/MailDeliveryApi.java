package com.posadvance.platform.notification.api;

import java.util.Map;

/**
 * Invitation delivery theo outbox Notification. Version dùng khi retry là
 * version delivery trả về từ invitationStatus.
 */
public interface MailDeliveryApi {
    Map<String, Object> invitationStatus(String id);

    Map<String, Object> retryInvitation(String id, Long expectedVersion);
}
