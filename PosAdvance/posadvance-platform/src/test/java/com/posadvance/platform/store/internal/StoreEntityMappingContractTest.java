package com.posadvance.platform.store.internal;

import com.posadvance.platform.membership.internal.entity.StoreInvitation;
import com.posadvance.platform.store.internal.entity.*;
import jakarta.persistence.*;
import org.junit.jupiter.api.Test;
import java.time.Instant;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class StoreEntityMappingContractTest {
    @Test
    void storeProfileMapsToCanonicalSchema() {
        assertTrue(Store.class.isAnnotationPresent(Entity.class));
        assertEquals("store", Store.class.getAnnotation(Table.class).name());
        assertEquals("store_schema", Store.class.getAnnotation(Table.class).schema());
    }

    @Test
    void auditPayloadAndReasonUseCorrectDataTypes() throws Exception {
        assertEquals(Map.class, StoreAudit.class.getDeclaredField("beforeData").getType());
        assertEquals(Map.class, StoreAudit.class.getDeclaredField("afterData").getType());
        assertEquals(String.class, StoreAudit.class.getDeclaredField("reason").getType());
    }

    @Test
    void invitationIdentityAndVersionAreNotNumericIdentityStrings() throws Exception {
        assertEquals(String.class, StoreInvitation.class.getDeclaredField("invitedBy").getType());
        assertEquals(Long.class, StoreInvitation.class.getDeclaredField("bindingVersion").getType());
        assertEquals("accepted_at",
                StoreInvitation.class.getDeclaredField("acceptedAt").getAnnotation(Column.class).name());
        assertFalse(
                StoreInvitation.class.getDeclaredField("tokenHash").getAnnotation(Column.class).nullable() == false);
    }

    @Test
    void configurationTimestampCanActuallyUpdate() throws Exception {
        assertTrue(StoreConfiguration.class.getDeclaredField("updatedAt").getAnnotation(Column.class).updatable());
    }
}
