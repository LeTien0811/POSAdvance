package com.posadvance.platform.merchant.api.merchant;

import java.util.Optional;

import com.posadvance.platform.merchant.api.dto.CreateOutboxEventCommand;

public interface MerchantOutboxApi {
    void append(CreateOutboxEventCommand command);

    Optional<String> findPayload(String eventId);

    void markPublished(String eventId);
}
