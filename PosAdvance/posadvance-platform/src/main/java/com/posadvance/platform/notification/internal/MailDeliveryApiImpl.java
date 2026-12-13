package com.posadvance.platform.notification.internal;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.notification.api.MailDeliveryApi;
import com.posadvance.platform.notification.api.NotificationApi.SourceKind;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
class MailDeliveryApiImpl implements MailDeliveryApi {
    private final NotificationDeliveryRepository deliveries;
    private final NotificationDeliveryManagement management;

    private String deliveryId(String invitationId) {
        if (invitationId == null || invitationId.isBlank()) throw denied();
        return deliveries.findFirstBySourceKindAndSourceIdOrderByCreatedAtDesc(SourceKind.MERCHANT_INVITATION,
                invitationId).map(NotificationDelivery::getDeliveryId).orElseThrow(this::denied);
    }

    @Override
    public Map<String, Object> invitationStatus(String invitationId) {
        Map<String, Object> response = new LinkedHashMap<>(management.status(deliveryId(invitationId)));
        response.put("invitationId", invitationId);
        return response;
    }

    @Override
    public Map<String, Object> retryInvitation(String invitationId, Long expectedVersion) {
        if (expectedVersion == null) throw denied();
        String id = deliveryId(invitationId);
        // Version là version của delivery trả bởi invitationStatus, không phải version lời mời.
        management.retry(id, expectedVersion);
        Map<String, Object> response = new LinkedHashMap<>(management.status(id));
        response.put("invitationId", invitationId);
        return response;
    }

    private BusinessException denied() {
        return new BusinessException("MAIL_DELIVERY_ACCESS_DENIED", HttpStatus.FORBIDDEN);
    }
}
