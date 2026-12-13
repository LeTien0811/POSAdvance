package com.posadvance.platform.common.context;

import java.util.Optional;

/** Read-only in-process execution evidence. No HTTP/header setter exists. */
public interface ApprovedExecutionActorApi {
    Optional<CurrentActorContext> currentApprovedActor();
}
