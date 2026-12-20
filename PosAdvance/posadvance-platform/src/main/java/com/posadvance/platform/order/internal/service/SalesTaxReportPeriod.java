package com.posadvance.platform.order.internal.service;

import com.posadvance.platform.common.exception.BusinessException;
import org.springframework.http.HttpStatus;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.regex.Pattern;

record SalesTaxReportPeriod(String label, String type, LocalDateTime start, LocalDateTime end) {
    static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final Pattern QUARTER = Pattern.compile("([0-9]{4})-Q([1-4])");
    private static final Pattern MONTH = Pattern.compile("[0-9]{4}-(0[1-9]|1[0-2])");
    private static final DateTimeFormatter VI = DateTimeFormatter.ofPattern("dd/MM/uuuu HH:mm:ss");

    static SalesTaxReportPeriod parse(String value) {
        String label = value == null ? "" : value.trim();
        if (label.startsWith("0000"))
            throw badPeriod();
        var q = QUARTER.matcher(label);
        if (q.matches()) {
            var start = YearMonth.of(Integer.parseInt(q.group(1)), 1 + 3*(Integer.parseInt(q.group(2))-1));
            return new SalesTaxReportPeriod(label,"QUARTER",start.atDay(1).atStartOfDay(),start.plusMonths(3).atDay(1).atStartOfDay());
        }
        if (MONTH.matcher(label).matches()) {
            var start = YearMonth.parse(label);
            return new SalesTaxReportPeriod(label,"MONTH",start.atDay(1).atStartOfDay(),start.plusMonths(1).atDay(1).atStartOfDay());
        }
        throw badPeriod();
    }

    // Instant mapping on the existing PostgreSQL timestamp-without-time-zone column is UTC.
    LocalDateTime utcStart(){ return LocalDateTime.ofInstant(start.atZone(ZONE).toInstant(), ZoneOffset.UTC); }
    LocalDateTime utcEnd(){ return LocalDateTime.ofInstant(end.atZone(ZONE).toInstant(), ZoneOffset.UTC); }
    String status(Instant now){ return now.isBefore(end.atZone(ZONE).toInstant()) ? "IN_PROGRESS" : "ENDED"; }
    String windowLabel(){ return "Từ "+VI.format(start)+" đến trước "+VI.format(end)+" ("+ZONE+")"; }
    private static BusinessException badPeriod() {
        return new BusinessException("Kỳ phải có dạng YYYY-MM hoặc YYYY-Qn (n từ 1 đến 4).",HttpStatus.BAD_REQUEST,"INVALID_TAX_REPORT_PERIOD");
    }
}
