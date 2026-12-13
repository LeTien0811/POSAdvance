package com.posadvance.platform.common.event;

/** Synchronous source event; the existing durable outbox persists it in the same transaction. */
public record NativeStoreIdentityDesiredStateChanged(String keycloakUserId, long revision, boolean roleRequired) {}
