package com.posadvance.platform.store.internal.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.store.api.dto.StoreStatus;
import org.junit.jupiter.api.Test;

/** STO-04/DEC-04: CLOSED là terminal ở V1. NOT_RUN. */
class StoreClosedTerminalTest {
    @Test
    void closedStoreCannotReopen() {
        assertThrows(BusinessException.class,
                () -> StoreWriteApiImpl.requireTransitionAllowed("CLOSED", StoreStatus.ACTIVE));
        assertThrows(BusinessException.class,
                () -> StoreWriteApiImpl.requireTransitionAllowed("CLOSED", StoreStatus.INACTIVE));
    }

    @Test
    void activeAndInactiveTransitionsRemainAllowed() {
        assertDoesNotThrow(() -> StoreWriteApiImpl.requireTransitionAllowed("ACTIVE", StoreStatus.INACTIVE));
        assertDoesNotThrow(() -> StoreWriteApiImpl.requireTransitionAllowed("INACTIVE", StoreStatus.ACTIVE));
        assertDoesNotThrow(() -> StoreWriteApiImpl.requireTransitionAllowed("ACTIVE", StoreStatus.CLOSED));
        assertDoesNotThrow(() -> StoreWriteApiImpl.requireTransitionAllowed("CLOSED", StoreStatus.CLOSED));
    }
}
