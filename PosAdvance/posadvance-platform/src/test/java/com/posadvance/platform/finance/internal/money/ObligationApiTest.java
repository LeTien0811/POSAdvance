package com.posadvance.platform.finance.internal.money;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.finance.api.ObligationApi;
import java.math.BigDecimal;
import java.util.*;
import org.junit.jupiter.api.Test;

/** Obligation public API: idempotent theo nguồn, xung đột dữ kiện, scope tenant (NOT_RUN). */
class ObligationApiTest {
    private final List<Obligation> store = new ArrayList<>();

    private ObligationService svc() {
        var repo = mock(ObligationRepository.class);
        when(repo.saveAndFlush(any())).thenAnswer(i -> {
            Obligation o = i.getArgument(0);
            // Mô phỏng @GeneratedValue UUID của JPA.
            try {
                var f = Obligation.class.getDeclaredField("id");
                f.setAccessible(true);
                if (f.get(o) == null) f.set(o, UUID.randomUUID());
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
            store.add(o);
            return o;
        });
        when(repo.findByMerchantIdAndSourceTypeAndSourceId(anyString(), anyString(), anyString()))
            .thenAnswer(i -> store.stream().filter(o -> o.getMerchantId().equals(i.getArgument(0))
                && o.getSourceType().equals(i.getArgument(1))
                && o.getSourceId().equals(i.getArgument(2))).findFirst());
        when(repo.findById(any())).thenAnswer(i -> store.stream()
            .filter(o -> o.getId().equals(i.getArgument(0))).findFirst());
        return new ObligationService(repo);
    }

    private static ObligationApi.CreateCommand cmd(String amount) {
        return new ObligationApi.CreateCommand("store-1", "ORDER_CREDIT", "credit-1",
            "VND", new BigDecimal(amount));
    }

    @Test void createIdempotentBySource() {
        var s = svc();
        var first = s.create("m1", cmd("500000"));
        var retry = s.create("m1", cmd("500000"));
        assertFalse(first.duplicate());
        assertTrue(retry.duplicate());
        assertEquals(first.obligationId(), retry.obligationId());
        assertEquals(1, store.size());
        assertEquals("OPEN", first.status());
        assertEquals(0, new BigDecimal("500000").compareTo(first.remainingAmount()));
    }

    @Test void sameSourceDifferentFactsConflict() {
        var s = svc();
        s.create("m1", cmd("500000"));
        assertThrows(BusinessException.class, () -> s.create("m1", cmd("400000")));
        assertThrows(BusinessException.class, () -> s.create("m1",
            new ObligationApi.CreateCommand("store-2", "ORDER_CREDIT", "credit-1",
                "VND", new BigDecimal("500000"))));
        assertThrows(BusinessException.class, () -> s.create("m1",
            new ObligationApi.CreateCommand("store-1", "ORDER_CREDIT", "credit-1",
                "USD", new BigDecimal("500000"))));
        assertEquals(1, store.size());
    }

    @Test void scopedReadsHideOtherTenant() {
        var s = svc();
        var created = s.create("m1", cmd("500000"));
        assertTrue(s.findBySource("m1", "ORDER_CREDIT", "credit-1").isPresent());
        assertTrue(s.findBySource("m2", "ORDER_CREDIT", "credit-1").isEmpty());
        assertTrue(s.findById("m1", created.obligationId()).isPresent());
        assertTrue(s.findById("m2", created.obligationId()).isEmpty());
        // Cùng nguồn ở Merchant khác là nghĩa vụ riêng, không xung đột.
        var other = s.create("m2", cmd("500000"));
        assertNotEquals(created.obligationId(), other.obligationId());
    }

    @Test void invalidCommandsRejected() {
        var s = svc();
        assertThrows(BusinessException.class, () -> s.create("m1", cmd("0")));
        assertThrows(BusinessException.class, () -> s.create("m1", cmd("-1")));
        assertThrows(BusinessException.class, () -> s.create("m1", cmd("100.001")));
        assertThrows(BusinessException.class, () -> s.create(" ", cmd("100")));
        assertThrows(BusinessException.class, () -> s.create("m1",
            new ObligationApi.CreateCommand(null, " ", "credit-1", "VND", new BigDecimal("100"))));
        assertTrue(store.isEmpty());
    }
}
