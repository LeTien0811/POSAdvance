package com.posadvance.platform.accounting.api.tax;

import java.time.Instant;

public record TaxGuardSnapshot(String merchantId,String profileVersionId,long revision,
        Instant effectiveFrom,Instant effectiveTo,Instant transactionDeadline,String assertionId) { }
