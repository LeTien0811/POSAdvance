package com.posadvance.platform.order.internal.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import static com.posadvance.platform.order.internal.dto.response.TaxAggregationResponse.Classification;

/** Read-only set projections for one merchant. All report routes use these same selection predicates. */
@Repository
class SalesTaxReportQueries {
    private static final String COMPLETE = """
            (o.status IN ('PAID','FULFILLED','COMPLETED')
                OR (o.status='AWAITING_PAYMENT' AND o.payment_method='DEBT' AND o.customer_id IS NOT NULL
                    AND EXISTS (SELECT 1 FROM finance_schema.customer_debt_entries d
                        WHERE d.order_id=o.id AND d.entry_type='CHARGE'
                          AND d.merchant_id=CASE WHEN o.merchant_id ~* '^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$'
                                                 THEN o.merchant_id::uuid END
                          AND d.customer_id::text=o.customer_id
                          AND d.amount=o.total_amount)))
            """;
    private static final String SALE_RANGE = "o.merchant_id=? AND o.tax_point_at>=? AND o.tax_point_at<? AND " + COMPLETE;
    private static final String VALID_SALE = """
            o.tax_calculation_status='CALCULATED' AND o.total_taxable_base IS NOT NULL AND o.total_vat_amount IS NOT NULL
            AND EXISTS (SELECT 1 FROM order_schema.order_items i WHERE i.order_id=o.id)
            AND NOT EXISTS (SELECT 1 FROM order_schema.order_items i WHERE i.order_id=o.id
                    AND (i.tax_category IS NULL OR i.line_total IS NULL
                          OR (i.tax_category IN ('TAXABLE_RATE','ZERO_RATE','STANDARD','TAXABLE')
                              AND (i.taxable_base IS NULL OR i.vat_amount IS NULL))))
            """;
    private static final String SALES_CTE = "WITH sales AS (SELECT o.* FROM order_schema.orders o WHERE " + SALE_RANGE + " AND (" + VALID_SALE + ")) ";
    // approved_at is a LocalDateTime from the existing return flow and the verified
    // deployment writes it as Vietnam wall time, unlike the order tax-point Instant.
    private static final String RETURN_RANGE = """
            FROM order_schema.return_cases r
            LEFT JOIN order_schema.orders o ON o.id=r.order_id AND o.merchant_id=r.merchant_id AND o.store_id=r.store_id
            WHERE r.merchant_id=? AND r.approved_at>=? AND r.approved_at<?
            AND r.refund_status IN ('APPROVED','PENDING_DISBURSEMENT','REFUNDED')
            """;
    // Legacy schema defaulted approved VAT to zero. A zero on a VAT-bearing original
    // is accepted only when there is durable evidence of the modern allocation workflow.
    private static final String VALID_RETURN = """
            o.id IS NOT NULL AND o.tax_calculation_status='CALCULATED'
            AND o.total_vat_amount IS NOT NULL AND r.approved_refund_amount>=0
            AND r.approved_vat_amount BETWEEN 0 AND LEAST(o.total_vat_amount,r.approved_refund_amount)
            AND (r.approved_vat_amount>0 OR r.approved_refund_amount=0 OR o.total_vat_amount=0
                 OR EXISTS (SELECT 1 FROM order_schema.return_refund_allocations a WHERE a.return_case_id=r.id))
            """;
    private static final String RETURNS_CTE = "WITH reductions AS (SELECT r.*,o.order_code,o.id AS original_id " +
            RETURN_RANGE + " AND (" + VALID_RETURN + ")) ";
    private final JdbcTemplate jdbc;

    SalesTaxReportQueries(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    record Gross(BigDecimal taxable,BigDecimal vat,BigDecimal nonTaxable,BigDecimal outside,BigDecimal payable,long count,long returned) { }
    record Reductions(BigDecimal amount,BigDecimal vat,long count) { }
    record ExceptionRow(String orderId,String code,String reason,BigDecimal amount) { }
    record Detail(String kind,String recordedAt,String orderCode,String returnCode,String storeId,
                  String taxCategory,String taxRateCode,BigDecimal beforeTax,BigDecimal vat,BigDecimal total) { }

    Gross gross(String m, SalesTaxReportPeriod p) {
        return jdbc.queryForObject(SALES_CTE+"""
                SELECT COALESCE(SUM(total_taxable_base),0),COALESCE(SUM(total_vat_amount),0),
                       COALESCE(SUM(total_non_taxable_amount),0),COALESCE(SUM(total_outside_scope_amount),0),
                       COALESCE(SUM(total_amount),0),COUNT(*),COUNT(*) FILTER (WHERE return_status<>'NOT_RETURNED')
                FROM sales
                """,(r,n)->new Gross(r.getBigDecimal(1),r.getBigDecimal(2),r.getBigDecimal(3),r.getBigDecimal(4),
                r.getBigDecimal(5),r.getLong(6),r.getLong(7)),m,p.utcStart(),p.utcEnd());
    }

    Reductions reductions(String m, SalesTaxReportPeriod p) {
        return jdbc.queryForObject(RETURNS_CTE+"""
                SELECT COALESCE(SUM(approved_refund_amount),0),COALESCE(SUM(approved_vat_amount),0),COUNT(*)
                FROM reductions
                """,(r,n)->new Reductions(r.getBigDecimal(1),r.getBigDecimal(2),r.getLong(3)),m,p.start(),p.end());
    }

    List<Classification> classifications(String m, SalesTaxReportPeriod p) {
        return jdbc.query(SALES_CTE+"""
                SELECT i.tax_category,i.tax_rate_code,i.vat_rate,COALESCE(SUM(i.taxable_base),0),
                  COALESCE(SUM(i.vat_amount),0),COALESCE(SUM(i.non_taxable_amount),0),
                  COALESCE(SUM(i.outside_scope_amount),0),COUNT(*),COUNT(DISTINCT o.id),
                  ARRAY_AGG(DISTINCT o.id::text ORDER BY o.id::text)
                FROM sales o JOIN order_schema.order_items i ON i.order_id=o.id
                GROUP BY i.tax_category,i.tax_rate_code,i.vat_rate
                ORDER BY i.tax_category,i.tax_rate_code,i.vat_rate
                """,(r,n)->new Classification(r.getString(1),r.getString(2),r.getBigDecimal(3),r.getBigDecimal(4),
                r.getBigDecimal(5),r.getBigDecimal(6),r.getBigDecimal(7),r.getLong(8),r.getLong(9),ids(r)),m,p.utcStart(),p.utcEnd());
    }

    List<ExceptionRow> exceptions(String m, SalesTaxReportPeriod p) {
        return jdbc.query("""
                SELECT o.id::text,COALESCE(o.order_code,o.id::text),'MISSING_TAX_POINT',o.total_amount
                FROM order_schema.orders o WHERE o.merchant_id=? AND o.tax_point_at IS NULL
                 AND o.created_at>=? AND o.created_at<? AND
                """+COMPLETE+"""
                UNION ALL
                SELECT o.id::text,COALESCE(o.order_code,o.id::text),
                    CASE WHEN o.tax_calculation_status='UNCLASSIFIED_LEGACY' THEN 'UNCLASSIFIED_LEGACY' ELSE 'MISSING_SALE_SNAPSHOT' END,
                    o.total_amount FROM order_schema.orders o WHERE
                """+SALE_RANGE+" AND ("+VALID_SALE+") IS NOT TRUE "+"""
                UNION ALL
                SELECT r.order_id::text,COALESCE(r.return_no,r.id::text),'MISSING_REDUCTION_EVIDENCE',r.approved_refund_amount
                """+RETURN_RANGE+" AND ("+VALID_RETURN+") IS NOT TRUE "+"""
                UNION ALL
                SELECT r.order_id::text,COALESCE(r.return_no,r.id::text),'MISSING_REDUCTION_APPROVAL_TIME',
                       r.approved_refund_amount
                FROM order_schema.return_cases r
                WHERE r.merchant_id=? AND r.approved_at IS NULL AND r.created_at>=? AND r.created_at<?
                  AND r.refund_status IN ('APPROVED','PENDING_DISBURSEMENT','REFUNDED')
                ORDER BY 3,2,1
                """,
                (r,n)->new ExceptionRow(r.getString(1),r.getString(2),r.getString(3),r.getBigDecimal(4)),
                m,p.start(),p.end(),m,p.utcStart(),p.utcEnd(),m,p.start(),p.end(),m,p.start(),p.end());
    }

    List<Detail> salesDetails(String m, SalesTaxReportPeriod p, int limit) {
        return jdbc.query(SALES_CTE+"""
                SELECT o.tax_point_at,COALESCE(o.order_code,o.id::text),o.store_id,i.tax_category,
                     i.tax_rate_code,i.vat_amount,i.line_total
                FROM sales o JOIN order_schema.order_items i ON i.order_id=o.id
                ORDER BY o.tax_point_at,o.id,i.id LIMIT ?
                """,(r,n)->{
            var vat=r.getBigDecimal(6);
            var total=r.getBigDecimal(7);
            // KCT/KKKNT may store no VAT amount: their classification explicitly states no charged VAT.
            if (vat==null) vat=BigDecimal.ZERO;
            var recorded=r.getObject(1,LocalDateTime.class).atOffset(ZoneOffset.UTC).atZoneSameInstant(SalesTaxReportPeriod.ZONE);
            return new Detail("SALE",recorded.toOffsetDateTime().toString(),r.getString(2),null,r.getString(3),r.getString(4),
                    r.getString(5),total.subtract(vat),vat,total);
        },m,p.utcStart(),p.utcEnd(),limit);
    }

    List<Detail> returnDetails(String m, SalesTaxReportPeriod p, int limit) {
        return jdbc.query(RETURNS_CTE+"""
                SELECT approved_at,COALESCE(order_code,original_id::text),return_no,store_id,
                       approved_refund_amount,approved_vat_amount
                FROM reductions ORDER BY approved_at,id LIMIT ?
                """,(r,n)->{
            var total=r.getBigDecimal(5).negate();
            var vat=r.getBigDecimal(6).negate();
            return new Detail("RETURN",r.getObject(1,LocalDateTime.class).atZone(SalesTaxReportPeriod.ZONE).toOffsetDateTime().toString(),
                    r.getString(2),r.getString(3),r.getString(4),null,null,total.subtract(vat),vat,total);
        },m,p.start(),p.end(),limit);
    }

    private static List<String> ids(ResultSet r) throws SQLException {
        var array=r.getArray(10);
        try {
            var values = (Object[]) array.getArray();
            var out = new ArrayList<String>(values.length);
            for (Object v : values) out.add(String.valueOf(v));
            return out;
        } finally { array.free(); }
    }
}
