package com.posadvance.platform.merchant.internal.service.event;

import com.posadvance.platform.common.event.NativeStoreIdentityDesiredStateChanged;
import com.posadvance.platform.common.spi.IdentityRoleOutboxPort;
import com.posadvance.platform.merchant.api.dto.CreateOutboxEventCommand;
import com.posadvance.platform.membership.api.identity.NativeStoreIdentityApi;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import java.time.*;
import java.util.*;

@Service
@RequiredArgsConstructor
class NativeStoreIdentityOutbox implements IdentityRoleOutboxPort {
    private final MerchantOutboxEventsService outbox;
    private final NativeStoreIdentityApi desired;

    @Transactional(propagation = Propagation.MANDATORY)
    public void nativeStoreAccepted(String member, String store, String user, long version) {
        desired.nativeStoreAccepted(member, store, user, version);
    }

    @org.springframework.context.event.EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void desiredChanged(NativeStoreIdentityDesiredStateChanged event) {

        UUID.fromString(event.keycloakUserId());
        if (event.revision() < 1) {
            throw new IllegalArgumentException("INVALID_IDENTITY_REVISION");
        }

        String id = "native-store-desired:" + event.keycloakUserId() + ":" + event.revision();

        var payload = Map.of(
                "eventId", id,
                "keycloakUserId", event.keycloakUserId(),
                "revision", event.revision(),
                "roleRequired", event.roleRequired(),
                "role", "STORE_STAFF");

        outbox.createOutboxEvent(new CreateOutboxEventCommand(
                id,
                "NATIVE_STORE_IDENTITY_DESIRED_STATE_CHANGED", 1,
                1,
                "STORE_SERVICE",
                "STORE_IDENTITY",
                event.keycloakUserId(),
                event.revision(),
                "identity.store-desired-state.v1",
                event.keycloakUserId(),
                LocalDateTime.now(),
                null,
                payload));
    }
}
