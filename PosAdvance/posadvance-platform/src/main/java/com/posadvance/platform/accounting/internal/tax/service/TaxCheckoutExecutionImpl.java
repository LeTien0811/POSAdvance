package com.posadvance.platform.accounting.internal.tax.service;

import com.posadvance.platform.accounting.api.tax.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class TaxCheckoutExecutionImpl implements TaxCheckoutExecution {
    private final TaxLocalWriteCoordinator coordinator;
    private final TaxProfileAccess access;
    private final TaxCheckoutProperties properties;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void requireLegacyCheckout(String merchantId, String storeId, TaxCheckoutReference reference) {
        // No live onboarding exists. Even turning the flag OFF must not downgrade an allowlisted Merchant.
        boolean targeted = properties.getMerchantAllowlist().contains(merchantId);
        if (reference == null && !targeted) return;
        var authority = access.requireLocal("POS_OPERATION");
        if (!authority.actor().merchantId().equals(merchantId)) throw scopeDenied();
        access.requireStore(authority.actor(), storeId);
        throw new TaxResolutionException(properties.isEnabled() && targeted
                ? "TAX_CHECKOUT_LEGAL_GATES_UNSATISFIED" : "TAX_CHECKOUT_DISABLED",
                "Tax checkout is not available; an approved execution quote/catalog, taxPoint and invoice contract is required");
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public TaxGuardSnapshot requireForLocalWrite(String merchantId, String storeId, Instant taxPointAt,
            String expectedProfileVersion, long expectedGuardRevision, UUID correlationId) {
        return coordinator.requireForCheckout(merchantId, storeId, taxPointAt,
                expectedProfileVersion, expectedGuardRevision, correlationId);
    }

    private static TaxResolutionException scopeDenied() {
        return new TaxResolutionException("TAX_CHECKOUT_SCOPE_DENIED", "Tax checkout scope denied");
    }
}
