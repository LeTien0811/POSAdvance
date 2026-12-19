package com.posadvance.platform.product.internal.uom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.product.api.VatClassificationApi;
import com.posadvance.platform.product.api.VatClassificationApi.VatSummaryView;
import com.posadvance.platform.product.internal.vat.VatClassificationService;
import com.posadvance.platform.product.internal.vat.VatClassificationService.CreateVatCommand;
import com.posadvance.platform.product.internal.vat.VatClassificationService.UpdateVatCommand;
import com.posadvance.platform.product.internal.vat.VatClassificationStore;

/**
 * Dot 3A Commit 2b: bat bien code/treatment/rate, EXEMPT rate null,
 * cua so hieu luc dong hai dau, dependency code + legacy, co
 * effectiveFromEditable/hasDependencies cho FE. Mock store, chua
 * chay phia Muse (NOT_RUN).
 */
class VatClassificationServiceTest {

    private VatClassificationStore store;
    private CurrentActorContextProvider actorProvider;
    private VatClassificationService service;

    @BeforeEach
    void setUp() {
        store = mock(VatClassificationStore.class);
        actorProvider = mock(CurrentActorContextProvider.class);
        // Clock co dinh 2026-12-19 Asia/Ho_Chi_Minh de test bien ngay on dinh.
        service = new VatClassificationService(store, actorProvider,
                Clock.fixed(Instant.parse("2026-12-19T10:30:00Z"),
                        java.time.ZoneId.of("Asia/Ho_Chi_Minh")));
        when(actorProvider.current()).thenReturn(new CurrentActorContext(
                "SYSTEM", "subject-1", "membership-1", null, "ADMIN",
                MembershipDomain.SYSTEM, null, null, null, null, null, null,
                null, null, null, null, null, null, null));
    }

    private VatSummaryView vat(String code, String legacy, String treatment,
            String rate, LocalDate from, LocalDate to, String status) {
        BigDecimal ratePercent = rate == null ? null : new BigDecimal(rate);
        return new VatSummaryView(code, legacy, "Ten " + code, null, treatment,
                ratePercent, VatClassificationApi.rateFractionOf(ratePercent), null,
                from, to, status, 1, false, true);
    }

    @Test
    void rateFractionHelper() {
        assertEquals(new BigDecimal("0.08"),
                VatClassificationApi.rateFractionOf(new BigDecimal("8.00")));
        assertEquals(null, VatClassificationApi.rateFractionOf(null));
    }

    @Test
    void exemptWithRateRejectedAndTaxableWithoutRateRejected() {
        BusinessException exempt = assertThrows(BusinessException.class, () ->
                service.createVat(new CreateVatCommand("VAT_X", "X", null, "EXEMPT",
                        new BigDecimal("5"), null, null, null, "tao ma")));
        assertEquals("VAT_RATE_INVALID", exempt.getMessage());
        BusinessException taxable = assertThrows(BusinessException.class, () ->
                service.createVat(new CreateVatCommand("VAT_Y", "Y", null, "TAXABLE",
                        null, null, null, null, "tao ma")));
        assertEquals("VAT_RATE_INVALID", taxable.getMessage());
    }

    @Test
    void immutableRateTreatmentCodeRejected() {
        VatSummaryView existing = vat("VAT_8", "RATE_8", "TAXABLE", "8.00",
                null, null, "ACTIVE");
        when(store.findByCode("VAT_8")).thenReturn(Optional.of(existing));
        BusinessException rate = assertThrows(BusinessException.class, () ->
                service.updateVat("VAT_8", new UpdateVatCommand(1L, null, null,
                        "Thue 8", null, null, new BigDecimal("10"), null, null, null,
                        null, null, "sua rate")));
        assertEquals("VAT_IMMUTABLE_FIELD", rate.getMessage());
        BusinessException treatment = assertThrows(BusinessException.class, () ->
                service.updateVat("VAT_8", new UpdateVatCommand(1L, null, null,
                        "Thue 8", null, "EXEMPT", null, null, null, null,
                        null, null, "sua treatment")));
        assertEquals("VAT_IMMUTABLE_FIELD", treatment.getMessage());
    }

    @Test
    void effectiveFromLockedWhenDependenciesExist() {
        VatSummaryView existing = vat("VAT_8", "RATE_8", "TAXABLE", "8.00",
                LocalDate.of(2026, 1, 1), null, "ACTIVE");
        when(store.findByCode("VAT_8")).thenReturn(Optional.of(existing));
        when(store.countActiveDependencies("VAT_8", "RATE_8")).thenReturn(7L);
        BusinessException ex = assertThrows(BusinessException.class, () ->
                service.updateVat("VAT_8", new UpdateVatCommand(1L, null, null,
                        "Thue 8", null, null, null, null,
                        LocalDate.of(2026, 2, 1), null, null, null, "doi hieu luc")));
        assertEquals("VAT_EFFECTIVE_FROM_LOCKED", ex.getMessage());
        assertEquals(7L, ex.getDetails().get("dependencyCount"));
    }

    @Test
    void listFlagsReflectDependencies() {
        VatSummaryView used = vat("VAT_8", "RATE_8", "TAXABLE", "8.00",
                null, null, "ACTIVE");
        VatSummaryView free = vat("VAT_5", "RATE_5", "TAXABLE", "5.00",
                null, null, "ACTIVE");
        when(store.search(any(), any(), any(), eq(25), eq(0)))
                .thenReturn(List.of(used, free));
        when(store.count(any(), any(), any())).thenReturn(2L);
        when(store.dependencyCountsByValue(any()))
                .thenReturn(Map.of("RATE_8", 3L));
        var page = service.listForSystem(null, null, null, 0, 25);
        assertTrue(page.content().get(0).hasDependencies());
        assertFalse(page.content().get(0).effectiveFromEditable());
        assertFalse(page.content().get(1).hasDependencies());
        assertTrue(page.content().get(1).effectiveFromEditable());
    }

    @Test
    void lockValidateWindowClosedBothEnds() {
        // Hom nay theo Clock co dinh o setUp: 2026-12-19 Asia/Ho_Chi_Minh.
        VatSummaryView endsToday = vat("VAT_8", "RATE_8", "TAXABLE", "8.00",
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 19), "ACTIVE");
        when(store.lockForShare("VAT_8")).thenReturn(Optional.of(endsToday));
        when(store.countActiveDependencies("VAT_8", "RATE_8")).thenReturn(0L);
        assertEquals("VAT_8", service.lockAndValidateActiveVat("VAT_8").code());

        VatSummaryView expired = vat("VAT_5", "RATE_5", "TAXABLE", "5.00",
                null, LocalDate.of(2026, 12, 18), "ACTIVE");
        when(store.lockForShare("VAT_5")).thenReturn(Optional.of(expired));
        BusinessException ex = assertThrows(BusinessException.class, () ->
                service.lockAndValidateActiveVat("VAT_5"));
        assertEquals("VAT_NOT_EFFECTIVE", ex.getMessage());
    }

    @Test
    void summariesStillReturnExpiredAndLegacyKey() {
        VatSummaryView expired = vat("VAT_5", "RATE_5", "TAXABLE", "5.00",
                null, LocalDate.of(2020, 1, 1), "INACTIVE");
        when(store.findByCodesOrLegacy(any())).thenReturn(List.of(expired));
        when(store.dependencyCountsByValue(any())).thenReturn(Map.of());
        Map<String, VatSummaryView> result =
                service.findSummariesByCodes(List.of("RATE_5"));
        assertEquals("VAT_5", result.get("RATE_5").code());
        assertEquals("VAT_5", result.get("VAT_5").code());
        assertEquals(Map.of(), service.findSummariesByCodes(List.of()));
        verify(store, never()).findByCodesOrLegacy(eq(List.of()));
    }

    @Test
    void inactivateWithDependencies409AndDuplicateCode409() {
        VatSummaryView existing = vat("VAT_8", "RATE_8", "TAXABLE", "8.00",
                null, null, "ACTIVE");
        when(store.findByCode("VAT_8")).thenReturn(Optional.of(existing));
        when(store.countActiveDependencies("VAT_8", "RATE_8")).thenReturn(2L);
        BusinessException ex = assertThrows(BusinessException.class, () ->
                service.changeVatStatus("VAT_8", "INACTIVE", 1L, "ngung ma"));
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertEquals(2L, ex.getDetails().get("dependencyCount"));

        when(store.existsCodeIgnoreCase("VAT_8")).thenReturn(true);
        BusinessException duplicate = assertThrows(BusinessException.class, () ->
                service.createVat(new CreateVatCommand("vat_8", "Trung", null,
                        "TAXABLE", new BigDecimal("8"), null, null, null, "tao trung")));
        assertEquals("VAT_CODE_ALREADY_EXISTS", duplicate.getMessage());
    }

    @Test
    void customerWriteForbidden() {
        when(actorProvider.current()).thenReturn(new CurrentActorContext(
                "MERCHANT", "subject-2", "membership-2", "m1", "OWNER",
                MembershipDomain.MERCHANT, null, null, null, null, null, null,
                null, null, null, null, null, null, null));
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.rejectCustomerWrite());
        assertEquals(HttpStatus.FORBIDDEN, ex.getStatus());
        assertEquals("VAT_SYSTEM_ONLY", ex.getMessage());
    }

    @Test
    void updateAndStatusChangeWithoutLegacyCode() {
        // Ma moi TESST legacy null: ca PUT sua va PATCH trang thai deu
        // qua countActiveDependencies, khong duoc vo DB_500 (hoi quy).
        VatSummaryView existing = vat("TESST", null, "TAXABLE", "5.00",
                null, null, "ACTIVE");
        VatSummaryView renamed = vat("TESST", null, "TAXABLE", "5.00",
                null, null, "ACTIVE");
        VatSummaryView inactive = vat("TESST", null, "TAXABLE", "5.00",
                null, null, "INACTIVE");
        when(store.countActiveDependencies("TESST", null)).thenReturn(0L);
        when(store.findByCode("TESST"))
                .thenReturn(Optional.of(existing), Optional.of(renamed),
                        Optional.of(existing), Optional.of(inactive));
        when(store.updateMetadata(eq("TESST"), eq(1L), eq("Ten moi"), any(),
                any(), any(), any(), eq("membership-1"))).thenReturn(1);
        when(store.updateStatus("TESST", 1L, "INACTIVE", "membership-1"))
                .thenReturn(1);

        assertEquals("TESST", service.updateVat("TESST",
                new UpdateVatCommand(1L, null, null, "Ten moi", null, null,
                        null, null, null, null, null, null, "sua ten")).code());
        assertEquals("INACTIVE", service.changeVatStatus("TESST", "INACTIVE",
                1L, "ngung ma").status());
    }
}
