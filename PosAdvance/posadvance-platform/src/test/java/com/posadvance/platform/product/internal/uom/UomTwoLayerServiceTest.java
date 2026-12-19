package com.posadvance.platform.product.internal.uom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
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
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import com.posadvance.platform.product.api.UnitOfMeasureApi.UnitDependencySummary;
import com.posadvance.platform.product.api.UnitOfMeasureApi.UnitDto;
import com.posadvance.platform.product.internal.repository.MerchantProductAssignmentRepository;
import com.posadvance.platform.product.internal.repository.ProductRepository;
import com.posadvance.platform.product.internal.uom.UnitOfMeasureService.CreateMerchantUnitCommand;
import com.posadvance.platform.product.internal.uom.UnitOfMeasureService.CreateSystemUnitCommand;
import com.posadvance.platform.product.internal.uom.UnitOfMeasureService.UpdateMerchantUnitCommand;
import com.posadvance.platform.product.internal.uom.UnitOfMeasureService.UpdateSystemUnitCommand;

/**
 * Dot 3A Commit 2a: namespace SYS_, khoa truong khi phu thuoc,
 * WorkingContext GROUP/MERCHANT/STORE, anti-enumeration, Query API
 * empty guard + lock validate. Mock store, chua chay phia Muse
 * (NOT_RUN).
 */
class UomTwoLayerServiceTest {

    private UnitOfMeasureStore store;
    private CurrentActorContextProvider actorProvider;
    private OrganizationBranchApi branches;
    private UnitOfMeasureService service;

    @BeforeEach
    void setUp() {
        store = mock(UnitOfMeasureStore.class);
        actorProvider = mock(CurrentActorContextProvider.class);
        branches = mock(OrganizationBranchApi.class);
        service = new UnitOfMeasureService(store, mock(ProductRepository.class),
                mock(MerchantProductAssignmentRepository.class), actorProvider, branches);
    }

    private CurrentActorContext actor(String scope, MembershipDomain domain,
            String merchantId, String groupId, String storeId) {
        return new CurrentActorContext(scope, "subject-1", "membership-1", merchantId,
                "OWNER", domain, storeId, null, null, null, null, null, null, null,
                null, null, groupId, null, null);
    }

    private UnitDto unit(String code, String source, String status, int precision,
            boolean fractional, long version) {
        return new UnitDto(code, "Ten " + code, "ky", "COUNT", status, precision,
                fractional, null, null, version, OffsetDateTime.now(), source, null, false);
    }

    @Test
    void systemCreateRequiresSysPrefixAndReason() {
        when(actorProvider.current()).thenReturn(
                actor("SYSTEM", MembershipDomain.SYSTEM, null, null, null));
        BusinessException prefix = assertThrows(BusinessException.class, () ->
                service.createSystemUnit(new CreateSystemUnitCommand(
                        "CRATE", "Ket", "ket", "PACKAGING", 0, false, null, null,
                        null, "tao don vi")));
        assertEquals("UOM_CODE_SYS_PREFIX_REQUIRED", prefix.getMessage());
        BusinessException reason = assertThrows(BusinessException.class, () ->
                service.createSystemUnit(new CreateSystemUnitCommand(
                        "SYS_CRATE", "Ket", "ket", "PACKAGING", 0, false, null, null,
                        null, "  ")));
        assertEquals("REASON_REQUIRED", reason.getMessage());
    }

    @Test
    void customerActorCannotUseSystemPath() {
        when(actorProvider.current()).thenReturn(
                actor("MERCHANT", MembershipDomain.MERCHANT, "m1", null, null));
        BusinessException ex = assertThrows(BusinessException.class, () ->
                service.listForSystem(null, null, null, 0, 25));
        assertEquals(HttpStatus.FORBIDDEN, ex.getStatus());
    }

    @Test
    void merchantCreateRejectsSysPrefixAndSystemCollision() {
        when(actorProvider.current()).thenReturn(
                actor("MERCHANT", MembershipDomain.MERCHANT, "m1", null, null));
        BusinessException prefix = assertThrows(BusinessException.class, () ->
                service.createMerchantUnit(null, null, new CreateMerchantUnitCommand(
                        "SYS_RO", "Ro", "ro", "COUNT", 0, false, null, null)));
        assertEquals("UOM_CODE_SYS_PREFIX_FORBIDDEN", prefix.getMessage());

        when(store.existsSystemCode("BOTTLE")).thenReturn(true);
        BusinessException collision = assertThrows(BusinessException.class, () ->
                service.createMerchantUnit(null, null, new CreateMerchantUnitCommand(
                        "bottle", "Chai rieng", "chai", "COUNT", 0, false, null, null)));
        assertEquals("UOM_CODE_ALREADY_EXISTS", collision.getMessage());
        assertEquals(HttpStatus.CONFLICT, collision.getStatus());
    }

    @Test
    void groupAndStoreWriteForbidden() {
        when(actorProvider.current()).thenReturn(
                actor("GROUP", MembershipDomain.GROUP, null, "g1", null));
        BusinessException group = assertThrows(BusinessException.class, () ->
                service.createMerchantUnit("GROUP", "g1", new CreateMerchantUnitCommand(
                        "RO", "Ro", "ro", "COUNT", 0, false, null, null)));
        assertEquals(HttpStatus.FORBIDDEN, group.getStatus());

        when(actorProvider.current()).thenReturn(
                actor("STORE", MembershipDomain.STORE, "m1", null, "s1"));
        when(branches.findActiveStoreBranch("s1")).thenReturn(Optional.of(
                new OrganizationBranchApi.Branch(null, "m1", "s1")));
        BusinessException storeEx = assertThrows(BusinessException.class, () ->
                service.createMerchantUnit("STORE", "s1", new CreateMerchantUnitCommand(
                        "RO", "Ro", "ro", "COUNT", 0, false, null, null)));
        assertEquals(HttpStatus.FORBIDDEN, storeEx.getStatus());
    }

    @Test
    void siblingMerchantUnitIs404AndSystemUnitIs403() {
        when(actorProvider.current()).thenReturn(
                actor("MERCHANT", MembershipDomain.MERCHANT, "m1", null, null));
        when(store.findMerchantUnit("m1", "RO")).thenReturn(Optional.empty());
        when(store.existsSystemCode("RO")).thenReturn(false);
        BusinessException sibling = assertThrows(BusinessException.class, () ->
                service.updateMerchantUnit(null, null, "RO",
                        new UpdateMerchantUnitCommand(0L, null, "Ro", "ro", "COUNT",
                                0, false, null, null)));
        assertEquals(HttpStatus.NOT_FOUND, sibling.getStatus());

        when(store.existsSystemCode("BOTTLE")).thenReturn(true);
        BusinessException system = assertThrows(BusinessException.class, () ->
                service.updateMerchantUnit(null, null, "BOTTLE",
                        new UpdateMerchantUnitCommand(0L, null, "Chai", "chai", "COUNT",
                                0, false, null, null)));
        assertEquals(HttpStatus.FORBIDDEN, system.getStatus());
    }

    @Test
    void missingExpectedVersionIs400() {
        when(actorProvider.current()).thenReturn(
                actor("MERCHANT", MembershipDomain.MERCHANT, "m1", null, null));
        BusinessException ex = assertThrows(BusinessException.class, () ->
                service.changeMerchantUnitStatus(null, null, "RO", "INACTIVE", null, null));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        assertEquals("EXPECTED_VERSION_REQUIRED", ex.getMessage());
    }

    @Test
    void precisionDecreaseLockedWhenInUseButIncreaseAllowed() {
        when(actorProvider.current()).thenReturn(
                actor("SYSTEM", MembershipDomain.SYSTEM, null, null, null));
        UnitDto kg = unit("KG", "SYSTEM", "ACTIVE", 3, true, 2);
        when(store.findUnit("KG")).thenReturn(Optional.of(kg));
        when(store.unitDependencies("KG")).thenReturn(
                new UnitDependencySummary("KG", 5, 0, 0, true));
        BusinessException decrease = assertThrows(BusinessException.class, () ->
                service.updateSystemUnit("KG", new UpdateSystemUnitCommand(
                        2L, null, "Kilogram", "kg", "COUNT", 2, true, null, null,
                        null, "sua precision")));
        assertEquals("UNIT_PRECISION_LOCKED_IN_USE", decrease.getMessage());

        when(store.updateUnit(eq("KG"), eq(2L), any(), any(), eq("COUNT"), eq(4),
                eq(true), any(), any(), any(), any())).thenReturn(1);
        UnitDto updated = service.updateSystemUnit("KG", new UpdateSystemUnitCommand(
                2L, null, "Kilogram", "kg", "COUNT", 4, true, null, null,
                null, "tang precision"));
        assertTrue(updated.fieldsLocked());
    }

    @Test
    void inactivateWithDependenciesIs409WithCounts() {
        when(actorProvider.current()).thenReturn(
                actor("MERCHANT", MembershipDomain.MERCHANT, "m1", null, null));
        when(store.findMerchantUnit("m1", "RO")).thenReturn(
                Optional.of(unit("RO", "MERCHANT", "ACTIVE", 0, false, 1)));
        when(store.merchantUnitDependencies("m1", "RO")).thenReturn(
                new UnitDependencySummary("RO", 3, 1, 0, true));
        BusinessException ex = assertThrows(BusinessException.class, () ->
                service.changeMerchantUnitStatus(null, null, "RO", "INACTIVE", 1L, null));
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertEquals(4L, ex.getDetails().get("totalCount"));
        verify(store, never()).updateMerchantUnitStatus(any(), any(), anyLong(), any(), any());
    }

    @Test
    void summariesEmptyGuardSkipsStore() {
        assertEquals(Map.of(), service.findSummariesByCodes("m1", List.of()));
        assertEquals(Map.of(), service.findSystemSummariesByCodes(null));
        verify(store, never()).findUnitsByCodes(any());
    }

    @Test
    void summariesMergeSystemAndMerchant() {
        when(store.findUnitsByCodes(any())).thenReturn(
                Map.of("KG", unit("KG", "SYSTEM", "ACTIVE", 3, true, 0)));
        when(store.findMerchantUnitsByCodes(eq("m1"), any())).thenReturn(
                Map.of("RO", unit("RO", "MERCHANT", "ACTIVE", 0, false, 0)));
        Map<String, UnitDto> result = service.findSummariesByCodes("m1", List.of("KG", "RO"));
        assertEquals(2, result.size());
        assertEquals("MERCHANT", result.get("RO").source());
    }

    @Test
    void lockValidateRejectsInactiveAndMerchantCodeWhenSystemOnly() {
        when(store.lockSystemUnitForShare("KG")).thenReturn(
                Optional.of(unit("KG", "SYSTEM", "INACTIVE", 3, true, 0)));
        BusinessException inactive = assertThrows(BusinessException.class, () ->
                service.lockAndValidateSelectableUom("m1", "KG", false));
        assertEquals("UNIT_INACTIVE", inactive.getMessage());

        when(store.lockSystemUnitForShare("RO")).thenReturn(Optional.empty());
        BusinessException systemOnly = assertThrows(BusinessException.class, () ->
                service.lockAndValidateSelectableUom("m1", "RO", true));
        assertEquals(HttpStatus.BAD_REQUEST, systemOnly.getStatus());
        verify(store, never()).lockMerchantUnitForShare(any(), any());
    }

    @Test
    void groupManageRequiresChildMerchant() {
        when(actorProvider.current()).thenReturn(
                actor("GROUP", MembershipDomain.GROUP, null, "g1", null));
        BusinessException ex = assertThrows(BusinessException.class, () ->
                service.listForManage("GROUP", "g1", "MERCHANT", null, null, null,
                        null, 0, 25));
        assertEquals("UOM_MERCHANT_FILTER_REQUIRED", ex.getMessage());
    }

    @Test
    void fractionalFalseWithPrecisionRejected() {
        when(actorProvider.current()).thenReturn(
                actor("MERCHANT", MembershipDomain.MERCHANT, "m1", null, null));
        BusinessException ex = assertThrows(BusinessException.class, () ->
                service.createMerchantUnit(null, null, new CreateMerchantUnitCommand(
                        "RO", "Ro", "ro", "COUNT", 2, false, null, null)));
        assertEquals("INVALID_UNIT_PRECISION", ex.getMessage());
        verify(store, never()).insertMerchantUnit(any(), any(), any(), any(), any(), any(),
                anyInt(), anyBoolean(), any(), any());
    }
}
