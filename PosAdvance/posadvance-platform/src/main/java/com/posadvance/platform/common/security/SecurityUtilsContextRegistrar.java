package com.posadvance.platform.common.security;

import com.posadvance.platform.common.context.CurrentActorContextProvider;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * Registers the authoritative actor-context provider with the static
 * {@link SecurityUtils} facade. Resolution is lazy (per call) to avoid a bean
 * cycle: the IAM provider implementation itself uses SecurityUtils JWT helpers.
 */
@Component
public class SecurityUtilsContextRegistrar implements DisposableBean {

    private final CurrentActorContextProvider registered;

    public SecurityUtilsContextRegistrar(ObjectProvider<CurrentActorContextProvider> provider) {
        this.registered = () -> {
            CurrentActorContextProvider resolved = provider.getIfAvailable();
            if (resolved == null) {
                throw new IllegalStateException("CURRENT_ACTOR_PROVIDER_UNAVAILABLE");
            }
            return resolved.current();
        };
        SecurityUtils.registerActorContextProvider(this.registered);
    }

    @Override
    public void destroy() {
        SecurityUtils.clearActorContextProviderIfSame(this.registered);
    }
}
