package com.posadvance.platform.common.utils;

import java.util.UUID;

import org.springframework.http.HttpStatus;

import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.exception.BusinessException;

public final class UuidUtils {
    public static UUID parseUuid(String rawValue, String errorMessage) {
        try {
            return UUID.fromString(rawValue.trim());
        } catch (IllegalArgumentException ex) {
            throw new BusinessException(errorMessage, HttpStatus.BAD_REQUEST);
        }
    }

    public static UUID parseActorUuid(CurrentActorContext actor) {
        if (actor == null) {
            return null;
        }
        if (actor.subject() != null && !actor.subject().isBlank()) {
            try {
                return UUID.fromString(actor.subject().trim());
            } catch (Exception ignored) {
            }
        }
        if (actor.membershipId() != null && !actor.membershipId().isBlank()) {
            try {
                return UUID.fromString(actor.membershipId().trim());
            } catch (Exception ignored) {
            }
        }
        return null;
    }
}
