package com.posadvance.platform.product.internal.uom;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;

import org.junit.jupiter.api.Test;

import com.posadvance.platform.authorization.api.permission.EffectivePermissions;
import com.posadvance.platform.authorization.api.workspace.ViewActionCatalogue;

/**
 * Dot 3A Commit 1: MANAGE -> READ ba cap UOM/VAT va ViewActionCatalogue
 * dong bo ma moi V5_142 (legacy SYSTEM_UNIT_MANAGEMENT song song).
 * Chua chay phia Muse (NOT_RUN).
 */
class UomVatPermissionCatalogueTest {

    @Test
    void manageIncludesReadForThreePairs() {
        assertTrue(EffectivePermissions.satisfies(Set.of("UOM_MANAGE"), "UOM_READ"));
        assertTrue(EffectivePermissions.satisfies(
                Set.of("SYSTEM_UOM_MANAGE"), "SYSTEM_UOM_READ"));
        assertTrue(EffectivePermissions.satisfies(
                Set.of("SYSTEM_VAT_MANAGE"), "SYSTEM_VAT_READ"));
        assertFalse(EffectivePermissions.satisfies(Set.of("UOM_READ"), "UOM_MANAGE"));
    }

    @Test
    void systemViewsFromNewAndLegacyCodes() {
        assertTrue(ViewActionCatalogue.systemViews(Set.of("SYSTEM_UOM_READ")).stream()
                .anyMatch(v -> v.id().equals("SYSTEM_UOM") && v.actions().contains("READ")));
        assertTrue(ViewActionCatalogue.systemViews(Set.of("SYSTEM_UNIT_MANAGEMENT")).stream()
                .anyMatch(v -> v.id().equals("SYSTEM_UOM") && v.actions().contains("MANAGE")));
        assertTrue(ViewActionCatalogue.systemViews(Set.of("SYSTEM_VAT_MANAGE")).stream()
                .anyMatch(v -> v.id().equals("SYSTEM_VAT") && v.actions().contains("MANAGE")));
    }

    @Test
    void merchantUnitsViewFromUomCodes() {
        assertTrue(ViewActionCatalogue.merchantBusinessPermissionViews().stream()
                .anyMatch(v -> v.permission().equals("UOM_READ")
                        && v.viewId().equals("UNITS")));
        assertTrue(ViewActionCatalogue.merchantBusinessPermissionViews().stream()
                .anyMatch(v -> v.permission().equals("UOM_MANAGE")
                        && v.viewId().equals("UNITS")));
    }
}
