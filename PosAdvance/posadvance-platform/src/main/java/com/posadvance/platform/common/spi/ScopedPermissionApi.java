package com.posadvance.platform.common.spi;
import com.posadvance.platform.common.context.CurrentActorContext;
/** Internal side-effect-free local-transaction evaluation; missing backend evidence is DENY. */
public interface ScopedPermissionApi {
    boolean allowed(CurrentActorContext actor,String permissionCode);
}
