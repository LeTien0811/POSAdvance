package com.posadvance.platform.document.internal.einvoice;

import com.posadvance.platform.common.exception.BusinessException;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** EIV lifecycle tests (source only, NOT_RUN): no fake issued/CQT. */
class EInvoiceLifecycleTest {
    @Test void connectedRequiresProviderEvidence() {
        assertThrows(BusinessException.class, () -> EInvoiceLifecycle.markIssued(
            EInvoiceLifecycle.Mode.CONNECTED, EInvoiceLifecycle.State.DRAFT, null));
        assertEquals(EInvoiceLifecycle.State.ISSUED, EInvoiceLifecycle.markIssued(
            EInvoiceLifecycle.Mode.CONNECTED, EInvoiceLifecycle.State.PENDING_PROVIDER,
            new EInvoiceLifecycle.Evidence("provider-ref", null, "xml-evidence")));
    }
    @Test void testIsolatedAndManualEvidence() {
        assertThrows(BusinessException.class, () -> EInvoiceLifecycle.markIssued(
            EInvoiceLifecycle.Mode.TEST, EInvoiceLifecycle.State.TEST_ONLY,
            new EInvoiceLifecycle.Evidence("p", "1", "e")));
        assertEquals(EInvoiceLifecycle.State.ISSUED_MANUAL, EInvoiceLifecycle.markIssued(
            EInvoiceLifecycle.Mode.MANUAL, EInvoiceLifecycle.State.DRAFT,
            new EInvoiceLifecycle.Evidence(null, "000123", "pdf-evidence")));
    }
    @Test void correctionObligationTracked() {
        var state = EInvoiceLifecycle.requireCorrection(EInvoiceLifecycle.State.ISSUED);
        assertEquals(EInvoiceLifecycle.State.CORRECTION_REQUIRED, state);
        assertThrows(BusinessException.class, () -> EInvoiceLifecycle.markCorrected(state, null));
    }
}
