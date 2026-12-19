package com.posadvance.platform.product.internal.vat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Hoi quy DB_500 doi trang thai ma VAT moi khong co legacy (vd TESST):
 * tham so null trong "? IS NOT NULL" lam PostgreSQL khong suy ra duoc
 * kieu du lieu. Store phai dung SQL rieng, khong truyen null.
 */
class VatClassificationStoreTest {

    @Test
    void countDependenciesWithoutLegacyDoesNotBindNullParameter() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        // Đợt 3B: đếm cả cột mới vat_classification_code lẫn cột
        // legacy vat_classification nên cùng một mã truyền hai lần.
        when(jdbc.queryForObject(anyString(), eq(Long.class), eq("TESST"),
                eq("TESST"))).thenReturn(0L);
        VatClassificationStore store = new VatClassificationStore(jdbc);

        assertEquals(0L, store.countActiveDependencies("TESST", null));

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc).queryForObject(sql.capture(), eq(Long.class), eq("TESST"),
                eq("TESST"));
        assertFalse(sql.getValue().contains("IS NOT NULL"));
    }

    @Test
    void countDependenciesWithLegacyCountsBothCodes() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        // Cả hai cột đều nhận cả mã mới lẫn mã legacy (IN hai giá
        // trị), một Product khớp nhiều nhánh vẫn chỉ đếm một lần.
        when(jdbc.queryForObject(anyString(), eq(Long.class), eq("VAT_8"),
                eq("RATE_8"), eq("VAT_8"), eq("RATE_8"))).thenReturn(3L);
        VatClassificationStore store = new VatClassificationStore(jdbc);

        assertEquals(3L, store.countActiveDependencies("VAT_8", "RATE_8"));
    }
}

