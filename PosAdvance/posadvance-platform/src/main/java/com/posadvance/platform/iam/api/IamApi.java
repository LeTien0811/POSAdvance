package com.posadvance.platform.iam.api;

import java.util.Optional;

/**
 * Public Contract for IAM identity verification across modules.
 */
public interface IamApi {

    /**
     * Retrieve the authenticated actor context from security context.
     *
     * @return current ActorContext or empty if unauthenticated / system call
     */
    Optional<ActorContext> getCurrentActor();
}
