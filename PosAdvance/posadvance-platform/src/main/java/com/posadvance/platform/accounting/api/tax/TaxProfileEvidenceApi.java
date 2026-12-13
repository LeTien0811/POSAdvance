package com.posadvance.platform.accounting.api.tax;
import java.util.Optional;
/** Exact immutable revision evidence, never substitutes today's effective profile for a sale. */
public interface TaxProfileEvidenceApi { Optional<TaxProfileVersionResponse> findVersion(String versionId); }
