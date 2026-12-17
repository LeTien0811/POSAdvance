package com.posadvance.platform.order.internal.service;

import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.order.internal.exception.StoreAccessDeniedException;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class OrderSelectedStoreFenceTest {
    private CurrentActorContext actor(String store) {
        return new CurrentActorContext("STORE", "subject", "membership", "merchant",
                "STAFF", null, store, null, null, null);
    }

    @Test
    void selectedStoreOnly() {
        assertDoesNotThrow(() -> OrderServiceImpl.requireSelectedReadStore(actor("a"), "a"));
        assertThrows(StoreAccessDeniedException.class,
                () -> OrderServiceImpl.requireSelectedReadStore(actor("a"), "b"));
        assertThrows(StoreAccessDeniedException.class,
                () -> OrderServiceImpl.requireSelectedReadStore(actor(null), "a"));
        assertThrows(StoreAccessDeniedException.class,
                () -> OrderServiceImpl.requireSelectedReadStore(actor("a"), null));
        assertThrows(StoreAccessDeniedException.class,
                () -> OrderServiceImpl.requireSelectedReadStore(null, "a"));
    }
}
