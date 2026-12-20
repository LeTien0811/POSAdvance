package com.posadvance.platform.order.internal.cart;

import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.customer.api.CustomerApi;
import com.posadvance.platform.customer.internal.CustomerProfile;
import com.posadvance.platform.customer.internal.CustomerProfileRepository;
import com.posadvance.platform.customer.internal.CustomerService;
import com.posadvance.platform.order.api.cart.CartContracts;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.BiFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 6B-1-BE: remainingSeconds kep >= 0 tu gio server, tim khach hien
 * huu chi doc theo ten/SDT mot phan (khong tao khach), tim khach POS
 * di qua CartAccess (POS_OPERATION tai Diem).
 */
class PosBackendContract6B1BeTest {

    @Test
    void remainingSecondsClampedAndNullWithoutExpiry() {
        Instant now = Instant.parse("2026-12-20T07:00:00Z");
        assertEquals(900L, CartContracts.calculateRemainingSeconds(now.plusSeconds(900), now));
        assertEquals(0L, CartContracts.calculateRemainingSeconds(now.minusSeconds(5), now));
        assertNull(CartContracts.calculateRemainingSeconds(null, now));
    }

    @Test
    void customerSearchByPartialPhoneIsReadOnly() {
        CustomerProfileRepository repo = mock(CustomerProfileRepository.class);
        var profile = new CustomerProfile("merchant-1", "Nguyễn Văn A",
                "nguyễn văn a", "0901234567", "0901234567");
        when(repo.searchExisting(eq("merchant-1"), anyString(), eq("090123"),
                any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(profile)));
        CustomerService service = new CustomerService(repo);

        var page = service.searchExisting("merchant-1", "+84 901 23", 0, 20);

        assertEquals(1, page.content().size());
        assertEquals("Nguyễn Văn A", page.content().get(0).name());
        verify(repo, never()).save(any());
    }

    @Test
    void customerSearchByPartialNameNormalizesKeyword() {
        CustomerProfileRepository repo = mock(CustomerProfileRepository.class);
        when(repo.searchExisting(eq("merchant-1"), eq("nguyễn"), eq(""),
                any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of()));
        CustomerService service = new CustomerService(repo);

        var page = service.searchExisting("merchant-1", "  Nguyễn ", 0, 20);

        assertEquals(0, page.totalElements());
        verify(repo, never()).save(any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void posCustomerSearchGoesThroughStoreAccess() {
        CartAccess access = mock(CartAccess.class);
        CustomerApi customers = mock(CustomerApi.class);
        var actor = new CurrentActorContext("STORE", "user-1", "member-1",
                "merchant-1", "STAFF");
        when(access.store(anyString(), any())).thenAnswer(invocation -> {
            BiFunction<CurrentActorContext, String, Object> action =
                    invocation.getArgument(1);
            return action.apply(actor, invocation.getArgument(0));
        });
        var expected = new CustomerApi.SearchPage(List.of(
                new CustomerApi.CustomerView(UUID.randomUUID(), "merchant-1",
                        "Nguyễn Văn A", "0901234567", false)), 1L, 0, 20);
        when(customers.searchExisting("merchant-1", "0901", 0, 20))
                .thenReturn(expected);

        var page = new PosCustomerService(access, customers)
                .search("store-1", "0901", 0, 20);

        assertEquals(expected, page);
        ArgumentCaptor<String> store = ArgumentCaptor.forClass(String.class);
        verify(access).store(store.capture(), any());
        assertEquals("store-1", store.getValue());
    }
}
