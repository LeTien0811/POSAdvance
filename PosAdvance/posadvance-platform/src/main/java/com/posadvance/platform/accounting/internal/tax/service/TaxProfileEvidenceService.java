package com.posadvance.platform.accounting.internal.tax.service;
import com.posadvance.platform.accounting.api.tax.*;
import com.posadvance.platform.accounting.internal.tax.repository.TaxpayerProfileVersionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.Optional;
@Service @RequiredArgsConstructor
public class TaxProfileEvidenceService implements TaxProfileEvidenceApi {
    private final TaxProfileAccess access;
    private final TaxpayerProfileVersionRepository versions;
    @Override @Transactional(readOnly=true)
    public Optional<TaxProfileVersionResponse> findVersion(String id) {
        var actor=access.require(TaxPermissions.TAX_EVIDENCE_VIEW);
        if(id==null||id.isBlank())return Optional.empty();
        return versions.findByProfileVersionIdAndMerchantId(id,actor.merchantId()).map(v->v.response());
    }
}
