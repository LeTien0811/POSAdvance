package com.posadvance.platform.group.internal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.posadvance.platform.group.api.GroupCapabilityApi.Capability;
import org.junit.jupiter.api.Test;

/** ARCH-01A: Capability record giữ hợp đồng JSON chuỗi và equals theo code. */
class CapabilityRecordTest {
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void jsonContractStaysPlainString() throws Exception {
        assertEquals("\"FINANCE\"", mapper.writeValueAsString(Capability.FINANCE));
        assertEquals(Capability.SALES, mapper.readValue("\"SALES\"", Capability.class));
    }

    @Test
    void equalityIsByCodeNotIdentity() {
        var fromJson = Capability.valueOf("INVENTORY");
        assertNotSame(Capability.INVENTORY, fromJson);
        assertEquals(Capability.INVENTORY, fromJson);
        assertEquals("INVENTORY", fromJson.name());
    }

    @Test
    void invalidCodeRejected() {
        assertThrows(IllegalArgumentException.class, () -> Capability.valueOf("finance"));
        assertThrows(IllegalArgumentException.class, () -> Capability.valueOf(""));
        assertThrows(IllegalArgumentException.class, () -> Capability.valueOf(null));
    }
}
