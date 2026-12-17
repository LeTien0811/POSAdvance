package com.posadvance.platform.accounting.internal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Đối soát thuế phải thấy mapping chỉ hiệu lực ở giữa kỳ (tra đầu/cuối kỳ
 * sẽ sót) và đoạn không mapping nào bao phủ dùng mặc định 33311.
 * Thuần logic đoạn, không chạm DB. NOT_RUN trong môi trường hiện tại.
 */
class SalesPostingAccountMappingResolverEffectiveWithinTest {

        private SalesPostingAccountMappingResolver.EffectiveMapping mapping(
                        String version,
                        String vat,
                        LocalDate from,
                        LocalDate to) {

                return new SalesPostingAccountMappingResolver.EffectiveMapping(
                                new SalesPostingAccountMappingResolver.Mapping(
                                                version,
                                                "1111",
                                                "1121",
                                                "5111",
                                                vat,
                                                "632",
                                                "1561",
                                                "131"),
                                from,
                                to,
                                OffsetDateTime.parse("2026-01-01T00:00:00Z"));
        }

        @Test
        void midPeriodOnlyMappingIsIncluded() {
                // Kỳ tháng 1: mặc định -> v2 (10-20/1, TK 33312) -> mặc định.
                // Tra đầu kỳ và cuối kỳ đều ra 33311, mapping giữa kỳ bị sót trước đây.
                var result = SalesPostingAccountMappingResolver.mappingsEffectiveWithin(
                                List.of(mapping("v2", "33312",
                                                LocalDate.of(2026, 1, 10), LocalDate.of(2026, 1, 20))),
                                LocalDate.of(2026, 1, 1), LocalDate.of(2026, 2, 1));
                assertEquals(List.of("33311", "33312"),
                                result.stream().map(m -> m.vatOutputAccount()).toList());
        }

        @Test
        void successiveMappingsAllIncludedInOrder() {
                var result = SalesPostingAccountMappingResolver.mappingsEffectiveWithin(
                                List.of(
                                                mapping("v1", "33311", LocalDate.of(2025, 1, 1),
                                                                LocalDate.of(2026, 1, 15)),
                                                mapping("v2", "33312", LocalDate.of(2026, 1, 15),
                                                                LocalDate.of(2026, 1, 25)),
                                                mapping("v3", "33313", LocalDate.of(2026, 1, 25), null)),
                                LocalDate.of(2026, 1, 1), LocalDate.of(2026, 2, 1));
                assertEquals(List.of("v1", "v2", "v3"),
                                result.stream().map(m -> m.policyVersion()).toList());
        }

        @Test
        void emptyOverlapFallsBackToDefault() {
                var result = SalesPostingAccountMappingResolver.mappingsEffectiveWithin(
                                List.of(), LocalDate.of(2026, 1, 1), LocalDate.of(2026, 2, 1));
                assertEquals(List.of("33311"),
                                result.stream().map(m -> m.vatOutputAccount()).toList());
        }
}
