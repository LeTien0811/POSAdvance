package com.posadvance.platform.finance.internal.shift;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;

final class CashLedgerMath {
    private CashLedgerMath() { }
    static CashPosition position(CashShiftView shift, List<CashShiftView.Receipt> sales, List<CashLedgerEntry> entries) {
        if (sales == null || entries == null) {
            throw CashShiftService.conflict("CASH_EVIDENCE_UNAVAILABLE");
        }
        BigDecimal opening = BigDecimal.ZERO;
        BigDecimal cashIn = BigDecimal.ZERO;
        BigDecimal refunds = BigDecimal.ZERO;
        BigDecimal otherCashOut = BigDecimal.ZERO;
        BigDecimal transfers = BigDecimal.ZERO;
        BigDecimal revenue = BigDecimal.ZERO;
        Set<String> currencies = new HashSet<>();
        for (var sale : sales) {
            CashShiftService.money(sale.amount());
            currency(currencies, sale.currencyCode());
            revenue = revenue.add(sale.amount());
        }
        StringBuilder hash = new StringBuilder(CashShiftService.hash(sales));
        for (var entry : entries) {
            if (!shift.id().equals(entry.shiftId())) {
                throw CashShiftService.conflict("CASH_JOURNAL_SCOPE_MISMATCH");
            }
            CashShiftService.money(entry.amount());
            currency(currencies, entry.currencyCode());
            switch (entry.kind()) {
                case "OPENING_FLOAT" -> opening = opening.add(entry.amount());
                case "CASH_IN" -> cashIn = cashIn.add(entry.amount());
                case "REFUND_CASH_OUT" -> refunds = refunds.add(entry.amount());
                case "OTHER_CASH_OUT" -> otherCashOut = otherCashOut.add(entry.amount());
                case "CASH_TRANSFER_OUT" -> transfers = transfers.add(entry.amount());
                default -> throw CashShiftService.conflict("UNKNOWN_CASH_JOURNAL_KIND");
            }
            // Giữ nguyên thứ tự và cách mã hóa trường để không đổi dấu vân tay bằng chứng đã lưu.
            Object[] evidenceFields = {entry.id(), entry.shiftId(), entry.kind(),
                    entry.amount().stripTrailingZeros().toPlainString(), entry.currencyCode(),
                    entry.giverId(), entry.recipientId(), entry.actorMembershipId(), entry.confirmedAt(),
                    entry.refundTransactionId(), entry.sourceKey(), entry.note()};
            for (Object value : evidenceFields) {
                String text = value == null ? null : value.toString();
                hash.append(text == null ? "-1:" : text.length() + ":" + text);
            }
        }
        if (currencies.size() > 1) throw CashShiftService.conflict("MIXED_CASH_CURRENCIES");
        BigDecimal expected = opening.add(revenue).add(cashIn).subtract(refunds).subtract(otherCashOut).subtract(transfers);
        if (expected.signum() < 0) throw CashShiftService.conflict("NEGATIVE_CASH_BALANCE");
        String digest;
        if(entries.isEmpty()) digest=CashShiftService.hash(sales);
        else try{digest=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(hash.toString().getBytes(StandardCharsets.UTF_8)));}catch(NoSuchAlgorithmException ex){throw new IllegalStateException(ex);}
        return new CashPosition(opening, revenue, cashIn, refunds, otherCashOut, transfers, expected,
                currencies.stream().findFirst().orElse(null), digest, entries);
    }
    static CashShiftView snapshot(CashShiftView s,List<CashShiftView.Receipt> sales,List<CashLedgerEntry> entries,long revision,boolean clearCount) {
        var p=position(s,sales,entries);var counted=clearCount?null:s.counted();
        return new CashShiftView(s.id(),s.merchantId(),s.storeId(),s.cashierId(),s.businessDate(),s.zoneId(),s.periodStart(),s.periodEnd(),s.status(),revision,List.copyOf(sales),p.evidenceHash(),p.expectedCash(),counted,counted==null?null:counted.subtract(p.expectedCash()),clearCount?null:s.countReason(),s.openedAt(),s.closedAt(),s.closeKey(),p);
    }
    private static void currency(Set<String> values,String code) {
        if(code==null || !code.matches("[A-Z]{3}")) throw CashShiftService.conflict("CASH_CURRENCY_UNVERIFIED");
        try { Currency.getInstance(code); } catch(IllegalArgumentException ex){throw CashShiftService.conflict("CASH_CURRENCY_UNVERIFIED");}
        values.add(code);
    }
}
