package com.posadvance.platform.common.spi;
import com.posadvance.platform.common.context.CurrentActorContext;
import java.util.*;
import java.util.function.Supplier;
/** Transaction fence order: explicit sorted native identity users (when required) -> Merchant -> sorted Stores -> bindings -> sorted memberships -> sorted roles -> sorted permissions. */
public interface AuthorizationFenceApi {
    <T> T withinGroup(String groupId, List<CurrentActorContext> actors, List<String> roleIds,
            List<String> permissionIds, List<String> identityUsers, Supplier<T> body);
    <T> T withinMany(String merchantId,List<String> storeIds,List<CurrentActorContext> actors,List<String> touchedRoles,List<String> touchedPermissionIds,List<String> identityUsers,Supplier<T> body);
    <T> T withinMany(String merchantId,List<String> storeIds,List<CurrentActorContext> actors,List<String> touchedRoles,List<String> touchedPermissionIds,Supplier<T> body);
    <T> T within(String merchantId,String storeId,List<CurrentActorContext> actors,List<String> touchedRoles,List<String> touchedPermissionIds,Supplier<T> body);
}
