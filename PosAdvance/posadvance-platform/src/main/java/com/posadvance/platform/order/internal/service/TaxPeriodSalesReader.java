package com.posadvance.platform.order.internal.service;

import com.posadvance.platform.accounting.api.tax.TaxPeriodSalesReadApi;
import java.time.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class TaxPeriodSalesReader implements TaxPeriodSalesReadApi {
    private final JdbcTemplate jdbc;

    @Override
    public boolean hasFinalizedSales(String merchant,Instant from,Instant to) {
        var zone=ZoneId.of("Asia/Ho_Chi_Minh");
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM order_schema.orders o WHERE o.merchant_id=?
                    AND ((o.tax_point_at>=? AND o.tax_point_at<?)
                         OR (o.tax_point_at IS NULL AND o.created_at>=? AND o.created_at<?))
                    AND (o.status IN ('PAID','FULFILLED','COMPLETED')
                         OR (o.status='AWAITING_PAYMENT' AND o.payment_method='DEBT' AND o.customer_id IS NOT NULL
                             AND EXISTS (SELECT 1 FROM finance_schema.customer_debt_entries d
                                 WHERE d.order_id=o.id AND d.entry_type='CHARGE'
                                   AND d.merchant_id::text = o.merchant_id AND d.customer_id::text=o.customer_id
                                   AND d.amount=o.total_amount))))
                """,Boolean.class,merchant,from.atOffset(ZoneOffset.UTC),to.atOffset(ZoneOffset.UTC),
                LocalDateTime.ofInstant(from,zone),LocalDateTime.ofInstant(to,zone)));
    }
}
