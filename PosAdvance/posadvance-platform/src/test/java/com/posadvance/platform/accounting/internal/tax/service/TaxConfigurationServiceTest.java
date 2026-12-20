package com.posadvance.platform.accounting.internal.tax.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.posadvance.platform.accounting.api.tax.DirectTaxBasis;
import com.posadvance.platform.accounting.api.tax.RoundingPolicy;
import com.posadvance.platform.accounting.api.tax.TaxCalculationMethod;
import com.posadvance.platform.accounting.api.tax.TaxDecisionAction;
import com.posadvance.platform.accounting.api.tax.TaxDecisionResponse;
import com.posadvance.platform.accounting.api.tax.TaxFilingPeriod;
import com.posadvance.platform.accounting.api.tax.TaxPermissions;
import com.posadvance.platform.accounting.api.tax.TaxProfileApprovalStatus;
import com.posadvance.platform.accounting.api.tax.TaxResolutionException;
import com.posadvance.platform.accounting.api.tax.TaxTimelineEntry;
import com.posadvance.platform.accounting.api.tax.TaxpayerType;
import com.posadvance.platform.accounting.api.tax.VatPricePolicy;
import com.posadvance.platform.accounting.internal.tax.domain.TaxpayerProfileVersion;
import com.posadvance.platform.accounting.internal.tax.repository.TaxDecisionStore;
import com.posadvance.platform.accounting.internal.tax.repository.TaxpayerProfileVersionRepository;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.merchant.api.dto.MerchantSummaryDto;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** TAX-UNLOCK-1: cấu hình trực tiếp, không phê duyệt. */
class TaxConfigurationServiceTest {
    private static final Instant RECORDED = Instant.parse("2026-12-20T12:00:00Z");
    private static final String MERCHANT = "merchant-1";
    private final CurrentActorContext actor =
            new CurrentActorContext("MERCHANT", "user-1", "mem-1", MERCHANT, "MERCHANT_OWNER");

    private TaxProfileAccess access;
    private TaxpayerProfileVersionRepository versions;
    private TaxDecisionStore store;
    private MerchantQueryApi merchants;
    private TaxConfigurationService service;

    @BeforeEach
    void setUp() {
        access = mock(TaxProfileAccess.class);
        versions = mock(TaxpayerProfileVersionRepository.class);
        store = mock(TaxDecisionStore.class);
        merchants = mock(MerchantQueryApi.class);
        var transactions = mock(PlatformTransactionManager.class);
        when(transactions.getTransaction(any(TransactionDefinition.class))).thenReturn(mock(TransactionStatus.class));
        service = new TaxConfigurationService(access, versions, store, transactions,
                new TaxCoordinationProperties(), merchants,
                new ObjectMapper().registerModule(new JavaTimeModule()));

        when(access.currentForLocalOperation()).thenReturn(actor);
        when(access.require(any())).thenReturn(actor);
        when(access.requireLocal(TaxPermissions.TAX_PROFILE_MANAGEMENT)).thenReturn(
                new TaxProfileAccess.LocalAuthority(actor, TaxPermissions.TAX_PROFILE_MANAGEMENT, "dec-1", 1L, "OK"));
        when(store.lock(MERCHANT)).thenReturn(0L);
        when(store.now(MERCHANT)).thenReturn(RECORDED);
        when(store.timeline(MERCHANT)).thenReturn(List.of());
        when(store.byKey(eq(MERCHANT), any())).thenReturn(Optional.empty());
        when(store.write(any())).thenReturn("{}");
        when(versions.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        when(merchants.getMerchantSummary(MERCHANT)).thenReturn(Optional.of(
                new MerchantSummaryDto(MERCHANT, "Công ty ABC", "0312345678", null)));
        if (!TransactionSynchronizationManager.isSynchronizationActive())
            TransactionSynchronizationManager.initSynchronization();
    }

    @AfterEach
    void tearDown() {
        TransactionSynchronizationManager.clearSynchronization();
    }

    private static byte[] raw(String json) {
        return json.getBytes(StandardCharsets.UTF_8);
    }

    @Test
    void firstCreditWizardDefaultsFromMerchantSummary() {
        var result = service.configure(
                raw("{\"calculationMethod\":\"CREDIT_METHOD\",\"filingPeriod\":\"QUARTERLY\"}"),
                UUID.randomUUID());

        assertFalse(result.replayed());
        var response = result.response();
        assertTrue(response.configured());
        assertEquals(TaxFilingPeriod.QUARTERLY, response.filingPeriod());
        // API không nhận taxCode từ client và không lấy từ tóm tắt Chuỗi
        // (summary có taxCode thì phiên bản mới vẫn null).
        assertNull(response.taxCode());
        // legalName mặc định = displayName của Chuỗi (summary không có legalName riêng).
        assertEquals("Công ty ABC", response.legalName());
        // taxpayerId luôn tự gán merchantId (định danh nội bộ), không bịa MST.
        assertEquals(MERCHANT, response.taxpayerId());
        assertEquals(TaxpayerType.ENTERPRISE, response.taxpayerType());
        assertEquals(Boolean.TRUE, response.vatRegistered());
        assertEquals(VatPricePolicy.INCLUSIVE, response.defaultVatPricePolicy());
        assertEquals(RoundingPolicy.PER_LINE, response.roundingPolicy());
        assertEquals(RECORDED, response.effectiveFrom());
        assertNull(response.effectiveTo());
        assertTrue(response.posSellingEnabled());
        assertNull(response.posSellingBlockedReason());

        var version = ArgumentCaptor.forClass(TaxpayerProfileVersion.class);
        verify(versions).saveAndFlush(version.capture());
        assertEquals(TaxProfileApprovalStatus.CONFIGURED, version.getValue().getApprovalStatus());
        assertEquals(TaxFilingPeriod.QUARTERLY, version.getValue().getFilingPeriod());
        assertNull(version.getValue().getApprovedBy());

        var event = ArgumentCaptor.forClass(TaxDecisionResponse.class);
        verify(store).append(event.capture(), any());
        assertEquals(TaxDecisionAction.CONFIGURE, event.getValue().action());
        assertFalse(event.getValue().ownerSelfApproval());
        assertEquals(1, event.getValue().afterTimeline().size());
        assertEquals(RECORDED, event.getValue().afterTimeline().getFirst().effectiveFrom());
        assertNull(event.getValue().afterTimeline().getFirst().effectiveTo());
        verify(store).advance(MERCHANT, 0L);
    }

    @Test
    void futureEffectiveSavesButPosNotYetEnabled() {
        var result = service.configure(raw("{\"calculationMethod\":\"CREDIT_METHOD\",\"filingPeriod\":\"MONTHLY\","
                + "\"effectiveFrom\":\"2027-01-01T00:00:00Z\"}"), UUID.randomUUID());
        assertTrue(result.response().configured());
        assertFalse(result.response().posSellingEnabled());
        assertEquals("TAX_CONFIGURATION_NOT_YET_EFFECTIVE", result.response().posSellingBlockedReason());
    }

    @Test
    void pastEffectiveFromRejected422() {
        var ex = assertThrows(TaxResolutionException.class, () -> service.configure(
                raw("{\"calculationMethod\":\"CREDIT_METHOD\",\"filingPeriod\":\"MONTHLY\","
                        + "\"effectiveFrom\":\"2026-12-20T11:59:59Z\"}"), UUID.randomUUID()));
        assertEquals("TAX_EFFECTIVE_FROM_IN_PAST", ex.getErrorCode());
        verify(store, never()).append(any(), any());
    }

    @Test
    void futureScheduleConflict409() {
        when(store.timeline(MERCHANT)).thenReturn(List.of(new TaxTimelineEntry("v-future",
                Instant.parse("2027-02-01T00:00:00Z"), null, "e-future")));
        when(versions.findByProfileVersionIdAndMerchantId("v-future", MERCHANT))
                .thenReturn(Optional.of(version("v-future", TaxProfileApprovalStatus.CONFIGURED)));
        var ex = assertThrows(TaxResolutionException.class, () -> service.configure(
                raw("{\"calculationMethod\":\"CREDIT_METHOD\",\"filingPeriod\":\"MONTHLY\","
                        + "\"effectiveFrom\":\"2027-01-01T00:00:00Z\"}"), UUID.randomUUID()));
        assertEquals("TAX_FUTURE_SCHEDULE_CONFLICT", ex.getErrorCode());
        verify(store, never()).append(any(), any());
    }

    @Test
    void containingEntryCutAndLegalNameInheritedButTaxIdentityNotInherited() {
        Instant past = Instant.parse("2026-01-01T00:00:00Z");
        when(store.timeline(MERCHANT)).thenReturn(List.of(new TaxTimelineEntry("v-old", past, null, "e-old")));
        when(versions.findByProfileVersionIdAndMerchantId("v-old", MERCHANT))
                .thenReturn(Optional.of(version("v-old", TaxProfileApprovalStatus.APPROVED)));

        var result = service.configure(
                raw("{\"calculationMethod\":\"CREDIT_METHOD\",\"filingPeriod\":\"QUARTERLY\"}"),
                UUID.randomUUID());

        // legalName kế thừa từ phiên bản gần nhất, không hỏi summary; nhưng
        // taxCode/taxpayerId KHÔNG kế thừa ngầm: bản cũ có cả hai là
        // "0999999999" mà bản mới vẫn taxCode null, taxpayerId = merchantId.
        assertNull(result.response().taxCode());
        assertEquals(MERCHANT, result.response().taxpayerId());
        assertEquals("Tên pháp lý cũ", result.response().legalName());
        var event = ArgumentCaptor.forClass(TaxDecisionResponse.class);
        verify(store).append(event.capture(), any());
        assertEquals("v-old", event.getValue().replacesVersionId());
        var after = event.getValue().afterTimeline();
        assertEquals(2, after.size());
        assertEquals(past, after.get(0).effectiveFrom());
        assertEquals(RECORDED, after.get(0).effectiveTo());
        assertEquals(RECORDED, after.get(1).effectiveFrom());
        assertNull(after.get(1).effectiveTo());
    }

    @Test
    void directMissingBasis422AndWithBasisSavedButPosBlocked() {
        var ex = assertThrows(TaxResolutionException.class, () -> service.configure(
                raw("{\"calculationMethod\":\"DIRECT_METHOD\",\"filingPeriod\":\"QUARTERLY\","
                        + "\"taxpayerType\":\"HOUSEHOLD_BUSINESS\"}"), UUID.randomUUID()));
        assertEquals("TAX_DIRECT_BASIS_REQUIRED", ex.getErrorCode());

        var result = service.configure(raw("{\"calculationMethod\":\"DIRECT_METHOD\",\"filingPeriod\":\"QUARTERLY\","
                + "\"taxpayerType\":\"HOUSEHOLD_BUSINESS\",\"directTaxBasis\":\"TURNOVER\"}"), UUID.randomUUID());
        assertTrue(result.response().configured());
        assertEquals(DirectTaxBasis.TURNOVER, result.response().directTaxBasis());
        assertFalse(result.response().posSellingEnabled());
        assertEquals("DIRECT_METHOD_NOT_YET_ENABLED", result.response().posSellingBlockedReason());
    }

    @Test
    void savesWithoutTaxCodeWhenMerchantHasNone() {
        // Chuỗi chưa có mã số thuế: vẫn lưu được, legalName mặc định displayName.
        when(merchants.getMerchantSummary(MERCHANT)).thenReturn(Optional.of(
                new MerchantSummaryDto(MERCHANT, "Công ty ABC", null, null)));
        var result = service.configure(
                raw("{\"calculationMethod\":\"CREDIT_METHOD\",\"filingPeriod\":\"MONTHLY\"}"),
                UUID.randomUUID());

        assertTrue(result.response().configured());
        assertNull(result.response().taxCode());
        assertEquals("Công ty ABC", result.response().legalName());
        assertEquals(MERCHANT, result.response().taxpayerId());
        assertTrue(result.response().posSellingEnabled());

        var version = ArgumentCaptor.forClass(TaxpayerProfileVersion.class);
        verify(versions).saveAndFlush(version.capture());
        assertNull(version.getValue().getTaxCode());
        assertEquals(TaxProfileApprovalStatus.CONFIGURED, version.getValue().getApprovalStatus());
        var event = ArgumentCaptor.forClass(TaxDecisionResponse.class);
        verify(store).append(event.capture(), any());
        assertEquals(TaxDecisionAction.CONFIGURE, event.getValue().action());
    }

    @Test
    void explicitLegalNameSavedWithoutTaxCode() {
        // legalName sửa tay được; lưu không cần taxCode (API không nhận trường này).
        var result = service.configure(raw("{\"calculationMethod\":\"CREDIT_METHOD\","
                + "\"filingPeriod\":\"QUARTERLY\",\"legalName\":\"Công ty TNHH ABC\"}"),
                UUID.randomUUID());
        assertTrue(result.response().configured());
        assertEquals("Công ty TNHH ABC", result.response().legalName());
        assertNull(result.response().taxCode());
        assertEquals(MERCHANT, result.response().taxpayerId());
    }

    @Test
    void identityMissing422() {
        // Thiếu legalName cuối cùng (displayName cũng trống) vẫn lỗi identity,
        // kể cả khi Chuỗi có mã số thuế.
        when(merchants.getMerchantSummary(MERCHANT)).thenReturn(Optional.of(
                new MerchantSummaryDto(MERCHANT, null, "0312345678", null)));
        var ex = assertThrows(TaxResolutionException.class, () -> service.configure(
                raw("{\"calculationMethod\":\"CREDIT_METHOD\",\"filingPeriod\":\"MONTHLY\"}"),
                UUID.randomUUID()));
        assertEquals("TAX_CONFIGURATION_IDENTITY_REQUIRED", ex.getErrorCode());
        verify(versions, never()).saveAndFlush(any());
        verify(store, never()).append(any(), any());
    }

    @Test
    void replaySameRawHashAndConflictOnDifferentBytes() throws Exception {
        String json = "{\"calculationMethod\":\"CREDIT_METHOD\",\"filingPeriod\":\"QUARTERLY\"}";
        String hash = HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest(raw(json)));
        var storedVersion = version("v-1", TaxProfileApprovalStatus.CONFIGURED);
        var event = new TaxDecisionResponse("e-1", MERCHANT, 1, TaxDecisionAction.CONFIGURE, "v-1", null,
                "user-1", "mem-1", "{}", false, "0".repeat(64), "Cấu hình thuế ban đầu",
                "Cấu hình thuế ban đầu", null, RECORDED, RECORDED, UUID.randomUUID().toString(),
                UUID.randomUUID().toString(), List.of(),
                List.of(new TaxTimelineEntry("v-1", RECORDED, null, "e-1")));
        when(store.byKey(eq(MERCHANT), any()))
                .thenReturn(Optional.of(new TaxDecisionStore.StoredDecision(event, hash)));
        when(versions.findByProfileVersionIdAndMerchantId("v-1", MERCHANT))
                .thenReturn(Optional.of(storedVersion));

        var replay = service.configure(raw(json), UUID.randomUUID());
        assertTrue(replay.replayed());
        assertEquals("v-1", replay.response().versionId());
        verify(versions, never()).saveAndFlush(any());
        verify(store, never()).append(any(), any());

        // Cùng key, khác byte (thêm khoảng trắng) = xung đột idempotency.
        var ex = assertThrows(TaxResolutionException.class,
                () -> service.configure(raw(json + " "), UUID.randomUUID()));
        assertEquals("TAX_IDEMPOTENCY_CONFLICT", ex.getErrorCode());
    }

    @Test
    void unknownFieldAndMissingFilingPeriodRejected400() {
        var unknown = assertThrows(BusinessException.class, () -> service.configure(
                raw("{\"calculationMethod\":\"CREDIT_METHOD\",\"filingPeriod\":\"MONTHLY\",\"effectiveTo\":null}"),
                UUID.randomUUID()));
        assertEquals(HttpStatus.BAD_REQUEST, unknown.getStatus());
        assertEquals("TAX_CONFIGURATION_INVALID", unknown.getErrorCode());

        var missing = assertThrows(BusinessException.class, () -> service.configure(
                raw("{\"calculationMethod\":\"CREDIT_METHOD\"}"), UUID.randomUUID()));
        assertEquals(HttpStatus.BAD_REQUEST, missing.getStatus());

        // taxpayerId/taxCode không còn là field của API cấu hình: gửi kèm là
        // field lạ, bị từ chối 400 thay vì âm thầm nhận từ client.
        var withTaxCode = assertThrows(BusinessException.class, () -> service.configure(
                raw("{\"calculationMethod\":\"CREDIT_METHOD\",\"filingPeriod\":\"MONTHLY\","
                        + "\"taxCode\":\"0312345678\"}"), UUID.randomUUID()));
        assertEquals(HttpStatus.BAD_REQUEST, withTaxCode.getStatus());
        var withTaxpayerId = assertThrows(BusinessException.class, () -> service.configure(
                raw("{\"calculationMethod\":\"CREDIT_METHOD\",\"filingPeriod\":\"MONTHLY\","
                        + "\"taxpayerId\":\"0312345678\"}"), UUID.randomUUID()));
        assertEquals(HttpStatus.BAD_REQUEST, withTaxpayerId.getStatus());
    }

    @Test
    void noManagementPermission403NoWrite() {
        when(access.requireLocal(TaxPermissions.TAX_PROFILE_MANAGEMENT))
                .thenThrow(new BusinessException("Tax access denied", HttpStatus.FORBIDDEN));
        var ex = assertThrows(BusinessException.class, () -> service.configure(
                raw("{\"calculationMethod\":\"CREDIT_METHOD\",\"filingPeriod\":\"MONTHLY\"}"),
                UUID.randomUUID()));
        assertEquals(HttpStatus.FORBIDDEN, ex.getStatus());
        verify(store, never()).append(any(), any());
        verify(versions, never()).saveAndFlush(any());
    }

    @Test
    void currentNotConfiguredAndScheduledAndConfigured() {
        when(store.effective(eq(MERCHANT), any())).thenReturn(List.of());
        when(store.timeline(MERCHANT)).thenReturn(List.of());
        var none = service.current(null);
        assertFalse(none.configured());
        assertEquals("PROFILE_MISSING", none.posSellingBlockedReason());
        assertFalse(none.posSellingEnabled());

        when(store.timeline(MERCHANT)).thenReturn(List.of(new TaxTimelineEntry("v-future",
                Instant.now().plusSeconds(86400), null, "e-future")));
        var scheduled = service.current(null);
        assertFalse(scheduled.configured());
        assertEquals("TAX_CONFIGURATION_NOT_YET_EFFECTIVE", scheduled.posSellingBlockedReason());

        Instant from = Instant.parse("2026-01-01T00:00:00Z");
        when(store.effective(eq(MERCHANT), any()))
                .thenReturn(List.of(new TaxTimelineEntry("v-1", from, null, "e-1")));
        when(versions.findByProfileVersionIdAndMerchantId("v-1", MERCHANT))
                .thenReturn(Optional.of(version("v-1", TaxProfileApprovalStatus.CONFIGURED)));
        when(store.byEventId(MERCHANT, "e-1")).thenReturn(Optional.empty());
        var current = service.current(RECORDED);
        assertTrue(current.configured());
        assertEquals(TaxFilingPeriod.QUARTERLY, current.filingPeriod());
        assertTrue(current.posSellingEnabled());
    }

    private TaxpayerProfileVersion version(String id, TaxProfileApprovalStatus status) {
        return TaxpayerProfileVersion.builder()
                .profileVersionId(id).versionNumber(id).merchantId(MERCHANT)
                .taxpayerId("0999999999").taxCode("0999999999").legalName("Tên pháp lý cũ")
                .taxpayerType(TaxpayerType.ENTERPRISE)
                .calculationMethod(TaxCalculationMethod.CREDIT_METHOD)
                .vatRegistered(true).roundingPolicy(RoundingPolicy.PER_LINE)
                .vatPricePolicy(VatPricePolicy.INCLUSIVE)
                .effectiveFrom(Instant.parse("2026-01-01T00:00:00Z")).effectiveTo(null)
                .approvalStatus(status)
                .approvedBy(status == TaxProfileApprovalStatus.APPROVED ? "approver" : null)
                .approvedAt(status == TaxProfileApprovalStatus.APPROVED ? RECORDED : null)
                .approvalEvidence(status == TaxProfileApprovalStatus.APPROVED ? "evidence" : null)
                .changedBy("user-1").changeReason("Cấu hình thuế ban đầu")
                .createdAt(RECORDED)
                .filingPeriod(status == TaxProfileApprovalStatus.CONFIGURED ? TaxFilingPeriod.QUARTERLY : null)
                .build();
    }
}
