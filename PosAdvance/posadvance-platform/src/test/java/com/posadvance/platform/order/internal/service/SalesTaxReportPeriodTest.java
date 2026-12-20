package com.posadvance.platform.order.internal.service;

import com.posadvance.platform.common.exception.BusinessException;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.TimeZone;

import static org.junit.jupiter.api.Assertions.*;

class SalesTaxReportPeriodTest {
    @Test void quarterEndsAtLocalMidnightEvenAcrossYearAndIndependentOfJvmZone() {
        var old=TimeZone.getDefault();
        try {
            for(var zone: new String[]{"UTC","America/Los_Angeles","Asia/Ho_Chi_Minh"}) {
                TimeZone.setDefault(TimeZone.getTimeZone(zone));
                var p=SalesTaxReportPeriod.parse("2026-Q4");
                assertEquals(LocalDateTime.parse("2026-09-30T17:00"),p.utcStart());
                assertEquals(LocalDateTime.parse("2026-12-31T17:00"),p.utcEnd());
                assertEquals("IN_PROGRESS",p.status(Instant.parse("2026-12-31T16:59:59.999999Z")));
                assertEquals("ENDED",p.status(Instant.parse("2026-12-31T17:00:00Z")));
                assertEquals("ENDED",p.status(Instant.parse("2026-12-31T17:00:01Z")));
                assertEquals("Từ 01/10/2026 00:00:00 đến trước 01/01/2027 00:00:00 (Asia/Ho_Chi_Minh)",p.windowLabel());
            }
        } finally { TimeZone.setDefault(old); }
    }

    @Test void monthAndInvalidFormats() {
        var p=SalesTaxReportPeriod.parse("2028-02");
        assertEquals(LocalDateTime.parse("2028-01-31T17:00"),p.utcStart());
        assertEquals(LocalDateTime.parse("2028-02-29T17:00"),p.utcEnd());
        for (var text:new String[]{"2026-Q0","2026-00","2026-13","2026-1","+02026-10","0000-01","2026-01.xlsx"}) {
            var ex=assertThrows(BusinessException.class,()->SalesTaxReportPeriod.parse(text));
            assertEquals(400,ex.getStatus().value());
        }
    }
}
