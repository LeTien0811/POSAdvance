package com.posadvance.platform.order.internal.cart;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.customer.api.CustomerApi;
import java.util.List;
import java.util.UUID;
import java.util.function.BiFunction;
import org.junit.jupiter.api.Test;

/**
 * 6B-1C-BE: PosCustomerService chi truyen merchantId tu actor da xac
 * minh qua CartAccess (POS_OPERATION tai Diem), khong nhan merchantId
 * tu client. Thieu quyen bi CartAccess chan truoc khi cham module khach.
 */
class PosCustomerServiceTest {

    @SuppressWarnings("unchecked")
    private PosCustomerService service(CustomerApi customers) {
        var access = mock(CartAccess.class);
        var actor = mock(CurrentActorContext.class);
        when(actor.merchantId()).thenReturn("merchant-1");
        when(access.store(eq("store-1"), any(BiFunction.class))).thenAnswer(inv -> {
            BiFunction<CurrentActorContext, String, Object> action = inv.getArgument(1);
            return action.apply(actor, "store-1");
        });
        return new PosCustomerService(access, customers);
    }

    @Test void lookupAndResolveUseVerifiedMerchant() {
        var customers = mock(CustomerApi.class);
        var lookup = new CustomerApi.PosLookupResult(
                CustomerApi.PosLookupState.NOT_FOUND, List.of());
        when(customers.lookupForPosDebt("merchant-1", "Trần Thị B", "0912345678"))
                .thenReturn(lookup);
        var id = UUID.randomUUID();
        when(customers.resolveForPosDebt("merchant-1", "Trần Thị B", "0912345678"))
                .thenReturn(new CustomerApi.PosResolveResult(id, "Trần Thị B", "0912345678", true));
        var svc = service(customers);
        assertEquals(lookup, svc.lookup("store-1", "Trần Thị B", "0912345678"));
        var resolved = svc.resolveForDebt("store-1", "Trần Thị B", "0912345678");
        assertEquals(id, resolved.customerId());
        assertTrue(resolved.created());
        verify(customers).lookupForPosDebt("merchant-1", "Trần Thị B", "0912345678");
        verify(customers).resolveForPosDebt("merchant-1", "Trần Thị B", "0912345678");
    }
}
