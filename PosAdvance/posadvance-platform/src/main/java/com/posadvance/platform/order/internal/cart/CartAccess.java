package com.posadvance.platform.order.internal.cart;

import com.posadvance.platform.common.context.*;
import com.posadvance.platform.common.spi.*;
import com.posadvance.platform.common.exception.BusinessException;
import jakarta.persistence.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import java.util.*;
import java.util.function.BiFunction;

@Component
@RequiredArgsConstructor
class CartAccess {
    private final CurrentActorContextProvider actors;
    private final MembershipAuthorityApi authority;
    private final ScopedPermissionApi permissions;
    private final AuthorizationFenceApi fences;
    private final OrderCartRepository carts;
    private final EntityManager em;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.posadvance.platform.finance.api.shift.OperationalShiftGate operationalShifts;

    private void authenticated() {
        if (!(SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken jwt)
                || !jwt.isAuthenticated())
            throw error("CART_AUTHENTICATION_REQUIRED", HttpStatus.UNAUTHORIZED);
    }

    CurrentActorContext actor(String store) {
        authenticated();
        try {
            var a = actors.current();
            if (a == null || blank(a.keycloakUserId()) || blank(a.membershipId()) || blank(a.merchantId())
                    || blank(store))
                throw denied();
            var verified = authority.resolve(new CurrentActorContext(a.membershipScope(), a.keycloakUserId(),
                    a.membershipId(), a.merchantId(), a.membershipType(), a.membershipDomain(), store, a.bindingId(),
                    a.bindingVersion(), a.membershipVersion())).actor();
            if (!permissions.allowed(verified, "POS_OPERATION"))
                throw denied();
            return verified;
        } catch (BusinessException ex) {
            if (ex.getStatus().is4xxClientError())
                throw denied();
            throw error("CART_AUTHORITY_UNAVAILABLE", HttpStatus.SERVICE_UNAVAILABLE);
        }
    }

    <T> T store(String store, BiFunction<CurrentActorContext, String, T> action) {
        var a = actor(store);
        return fences.within(a.merchantId(), store, List.of(a), List.of(), List.of(), () -> {
            if (operationalShifts != null) {
                operationalShifts.fence(a.merchantId(), store);
            }
            var current = actor(store);
            return action.apply(current, store);
        });
    }

    <T> T locked(UUID id, BiFunction<OrderCart, CurrentActorContext, T> action) {
        authenticated();
        if (id == null)
            throw denied();
        var selected = actors.current();
        if (selected == null)
            throw denied();
        var observed = carts.findById(id).orElseThrow(CartAccess::denied);
        // Uniform foreign/missing denial before resolving a foreign document's Store.
        ownSelected(observed, selected);
        var a = actor(observed.getStoreId());
        own(observed, a);
        return store(observed.getStoreId(), (current, store) -> {
            var c = carts.lock(id).orElseThrow(CartAccess::denied);
            em.refresh(c, LockModeType.PESSIMISTIC_WRITE);
            own(c, current);
            return action.apply(c, current);
        });
    }

    private void ownSelected(OrderCart c, CurrentActorContext a) {
        if (!Objects.equals(c.getMerchantId(), a.merchantId()) || !Objects.equals(c.getMembershipId(), a.membershipId())
                || !Objects.equals(c.getMembershipDomain(), a.membershipDomain().name())
                || !Objects.equals(c.getCreatorId(), a.keycloakUserId()))
            throw denied();
    }

    void own(OrderCart c, CurrentActorContext a) {
        if (!Objects.equals(c.getMerchantId(), a.merchantId()) || !Objects.equals(c.getStoreId(), a.storeId())
                || !Objects.equals(c.getMembershipId(), a.membershipId())
                || !Objects.equals(c.getMembershipDomain(), a.membershipDomain().name())
                || !Objects.equals(c.getCreatorId(), a.keycloakUserId()))
            throw denied();
    }

    static void open(OrderCart c) {
        if (!Set.of("ACTIVE", "PREPARED").contains(c.getStatus())
                || (c.getExpiresAt() != null && !c.getExpiresAt().isAfter(java.time.Instant.now())))
            throw error("CART_NOT_OPEN", HttpStatus.CONFLICT);
    }

    static void version(OrderCart c, long expected) {
        if (expected < 1 || c.getVersion() != expected)
            throw error("CART_VERSION_CHANGED", HttpStatus.CONFLICT);
    }

    static boolean blank(String s) {
        return s == null || s.isBlank() || s.length() > 255;
    }

    static BusinessException denied() {
        return error("CART_ACCESS_DENIED", HttpStatus.FORBIDDEN);
    }

    static BusinessException error(String code, HttpStatus status) {
        return new BusinessException(code, status);
    }
}
