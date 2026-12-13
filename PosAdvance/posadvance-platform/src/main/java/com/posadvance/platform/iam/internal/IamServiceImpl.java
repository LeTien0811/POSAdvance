package com.posadvance.platform.iam.internal;

import com.posadvance.platform.iam.api.ActorContext;
import com.posadvance.platform.iam.api.IamApi;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.Optional;

/**
 * Internal implementation of IamApi.
 * Encapsulated within iam.internal package.
 */
@Service
class IamServiceImpl implements IamApi {

    @Override
    public Optional<ActorContext> getCurrentActor() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof Jwt jwt)) {
            return Optional.empty();
        }

        String userId = jwt.getSubject();
        String merchantId = jwt.getClaimAsString("merchant_id");
        String storeId = jwt.getClaimAsString("store_id");
        String membershipType = jwt.getClaimAsString("membership_type");

        return Optional.of(new ActorContext(
                userId,
                merchantId,
                storeId,
                membershipType,
                Collections.emptySet(),
                Collections.emptySet()
        ));
    }
}
