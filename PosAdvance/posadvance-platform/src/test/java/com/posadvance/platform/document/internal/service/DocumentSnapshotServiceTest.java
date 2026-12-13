package com.posadvance.platform.document.internal.service;

import com.posadvance.platform.common.exception.BusinessException;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** DOC snapshot/scope tests (source only, NOT_RUN). */
class DocumentSnapshotServiceTest {
    @Test void sha256StableAndScopeEnforced() {
        var snap = DocumentSnapshotService.snapshot("invoice-content-v1");
        assertEquals(64, snap.sha256().length());
        assertTrue(DocumentSnapshotService.matches("invoice-content-v1", snap.sha256()));
        assertThrows(BusinessException.class, () ->
            DocumentSnapshotService.requireDownloadScope("M1","S1","M2","S1"));
        assertThrows(BusinessException.class, () ->
            DocumentSnapshotService.requireDownloadScope("M1","S1","M1","S2"));
    }
}
