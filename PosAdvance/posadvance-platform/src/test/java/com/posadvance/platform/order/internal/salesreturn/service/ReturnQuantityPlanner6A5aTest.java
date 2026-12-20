package com.posadvance.platform.order.internal.salesreturn.service;

import com.posadvance.platform.common.exception.BusinessException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 6A-5a: tra theo don vi ban, hoan kho/COGS theo don vi co so, multi-lot. */
class ReturnQuantityPlanner6A5aTest {
    private static BigDecimal bd(String value) {
        return new BigDecimal(value);
    }

    @Test
    void thungSnapshotConvertsToBaseQuantity() {
        var snapshot = ReturnQuantityPlanner.snapshot(
                "THUNG", bd("2"), bd("24"), "LON", bd("48"), bd("2"));
        assertThat(snapshot.soldUnitCode()).isEqualTo("THUNG");
        assertThat(ReturnQuantityPlanner.baseQuantity(bd("1"), snapshot.conversionRate()))
                .isEqualByComparingTo("24.0000");
    }

    @Test
    void missingSnapshotEvidenceIsNotInvented() {
        assertThatThrownBy(() -> ReturnQuantityPlanner.snapshot(
                "THUNG", bd("2"), null, "LON", null, bd("2")))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("RETURN_UNIT_SNAPSHOT_MISSING");
    }

    @Test
    void multiLotPlanSubtractsPriorPartialReturns() {
        var original = List.of(
                new ReturnQuantityPlanner.LotPlan("LOT-A", bd("30"), bd("5000")),
                new ReturnQuantityPlanner.LotPlan("LOT-B", bd("18"), bd("5200")));
        var plan = ReturnQuantityPlanner.planLots(
                bd("18"), original, Map.of("LOT-A", bd("30")), null);
        assertThat(plan).hasSize(1);
        assertThat(plan.get(0).lotId()).isEqualTo("LOT-B");
        assertThat(plan.get(0).baseQuantity()).isEqualByComparingTo("18");
        assertThatThrownBy(() -> ReturnQuantityPlanner.planLots(
                bd("24"), original, Map.of("LOT-A", bd("30")), null))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("RETURN_EXCEEDS_ORIGINAL_LOT_ALLOCATION");
    }

    @Test
    void multiLotPlanSplitsAcrossRemainingLots() {
        var original = List.of(
                new ReturnQuantityPlanner.LotPlan("LOT-A", bd("10"), bd("5000")),
                new ReturnQuantityPlanner.LotPlan("LOT-B", bd("38"), bd("5200")));
        var plan = ReturnQuantityPlanner.planLots(bd("24"), original, Map.of(), null);
        assertThat(plan).extracting(ReturnQuantityPlanner.LotPlan::baseQuantity)
                .containsExactly(bd("10.0000"), bd("14.0000"));
    }

    @Test
    void specifiedLotCapAndUnknownLotAreBlocked() {
        var original = List.of(new ReturnQuantityPlanner.LotPlan("LOT-A", bd("10"), bd("5000")));
        assertThatThrownBy(() -> ReturnQuantityPlanner.planLots(
                bd("24"), original, Map.of(), "LOT-A"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("LOT_NOT_IN_ORIGINAL_SALE");
        assertThatThrownBy(() -> ReturnQuantityPlanner.planLots(
                bd("1"), original, Map.of(), "LOT-X"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("LOT_NOT_IN_ORIGINAL_SALE");
    }

    @Test
    void decimalPartialReturnsKeepScaleFour() {
        assertThat(ReturnQuantityPlanner.baseQuantity(bd("0.3333"), bd("3")))
                .isEqualByComparingTo("0.9999");
        assertThat(ReturnQuantityPlanner.baseQuantity(bd("0.6667"), bd("3")))
                .isEqualByComparingTo("2.0001");
    }
}
