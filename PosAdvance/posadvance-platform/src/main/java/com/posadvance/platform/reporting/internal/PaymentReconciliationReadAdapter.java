package com.posadvance.platform.reporting.internal;

import com.posadvance.platform.finance.api.query.*;
import jakarta.persistence.*;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.data.domain.*;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.util.*;

/** Explicit read-only integration boundary for exact paged reconciliation across
 * Order and Finance read tables. Neither domain owns cross-domain SQL. No commands,
 * repositories/entities from either module or callbacks into their services. */
@Repository
@Transactional(readOnly=true)
public class PaymentReconciliationReadAdapter implements PaymentReconciliationQuery {
    @PersistenceContext private EntityManager entityManager;
    public PaymentReconciliationReadAdapter() {}
    public PaymentReconciliationReadAdapter(EntityManager em) {this.entityManager=em;}
    @Override public Page<PaymentReconciliationRow> query(List<String> storeIds,String filterStatus,Pageable pageable) {
        if(storeIds==null || storeIds.isEmpty())return Page.empty(pageable);
        if(storeIds.stream().anyMatch(s -> s==null || s.isBlank()))throw new IllegalArgumentException("Verified Store scope required");
        String innerCteSql = """
            SELECT 
                pt.order_id AS order_id,
                o.order_code AS order_code,
                pt.store_id AS store_id,
                o.total_amount AS order_amount,
                COALESCE(o.status, 'UNKNOWN') AS order_status,
                CAST(pt.id AS VARCHAR) AS transaction_id,
                pt.amount AS transaction_amount,
                pt.status AS transaction_status,
                pt.payment_method AS payment_method,
                pt.payos_order_code AS payos_order_code,
                ABS(COALESCE(o.total_amount, 0) - COALESCE(pt.amount, 0)) AS difference,
                CASE 
                    WHEN UPPER(pt.status) = 'PENDING' THEN 'PENDING'
                    WHEN UPPER(pt.status) = 'SUCCESS' THEN
                        CASE
                            WHEN o.id IS NULL THEN 'UNMATCHED_PAYMENT'
                            WHEN UPPER(o.status) IN ('PAID', 'COMPLETED', 'FULFILLED') THEN
                                CASE WHEN o.total_amount = pt.amount THEN 'MATCHED' ELSE 'AMOUNT_MISMATCH' END
                            WHEN UPPER(o.status) IN ('CANCELLED', 'EXPIRED') THEN 'UNMATCHED_PAYMENT'
                            WHEN UPPER(o.status) IN ('AWAITING_PAYMENT', 'PENDING_PAYMENT') THEN 'ORDER_SYNC_PENDING'
                            ELSE 'SETTLEMENT_PENDING'
                        END
                    ELSE 'UNMATCHED_PAYMENT'
                END AS recon_status,
                pt.created_at AS occurred_at
            FROM finance_schema.payment_transactions pt
            LEFT JOIN order_schema.orders o ON pt.order_id = CAST(o.id AS VARCHAR) AND pt.store_id = o.store_id
            WHERE pt.store_id IN (:storeIds)

            UNION ALL

            SELECT
                CAST(o.id AS VARCHAR) AS order_id,
                o.order_code AS order_code,
                o.store_id AS store_id,
                o.total_amount AS order_amount,
                o.status AS order_status,
                'NO_RECORD' AS transaction_id,
                0.0000 AS transaction_amount,
                'MISSING' AS transaction_status,
                COALESCE(o.payment_method, 'ONLINE') AS payment_method,
                CAST(NULL AS BIGINT) AS payos_order_code,
                COALESCE(o.total_amount, 0) AS difference,
                'MISSING_PAYMENT_EVIDENCE' AS recon_status,
                o.created_at AS occurred_at
            FROM order_schema.orders o
            WHERE o.store_id IN (:storeIds)
              AND UPPER(o.status) IN ('PAID', 'COMPLETED', 'FULFILLED')
              AND (o.payment_method IS NULL OR UPPER(o.payment_method) NOT IN ('CASH', 'MANUAL_TRANSFER'))
              AND NOT EXISTS (
                  SELECT 1 FROM finance_schema.payment_transactions pt2
                  WHERE pt2.order_id = CAST(o.id AS VARCHAR)
                    AND UPPER(pt2.status) = 'SUCCESS'
              )
        """;

        String filterClause = (filterStatus != null) ? " WHERE recon_status = :filterStatus " : "";

        // 1. Exact Database Count Query
        String countSql = "WITH combined_recon AS (" + innerCteSql + ") SELECT COUNT(*) FROM combined_recon" + filterClause;
        Query countQuery = entityManager.createNativeQuery(countSql);
        countQuery.setParameter("storeIds", storeIds);
        if (filterStatus != null) {
            countQuery.setParameter("filterStatus", filterStatus);
        }
        long totalElements = ((Number) countQuery.getSingleResult()).longValue();
        if (totalElements == 0) {
            return Page.empty(pageable);
        }

        // 2. Exact Database Paged Data Query with Stable Sorting
        String dataSql = "WITH combined_recon AS (" + innerCteSql + ") SELECT " +
                "order_id, order_code, store_id, order_amount, order_status, " +
                "transaction_id, transaction_amount, transaction_status, payment_method, " +
                "payos_order_code, difference, recon_status, occurred_at " +
                "FROM combined_recon" + filterClause +
                " ORDER BY occurred_at DESC, order_id DESC, transaction_id DESC LIMIT :limit OFFSET :offset";

        Query dataQuery = entityManager.createNativeQuery(dataSql);
        dataQuery.setParameter("storeIds", storeIds);
        if (filterStatus != null) {
            dataQuery.setParameter("filterStatus", filterStatus);
        }
        dataQuery.setParameter("limit", pageable.getPageSize());
        dataQuery.setParameter("offset", pageable.getOffset());

        @SuppressWarnings("unchecked")
        List<Object[]> rows = dataQuery.getResultList();

        var result=new ArrayList<PaymentReconciliationRow>();
        for(Object[] r:rows) result.add(new PaymentReconciliationRow(text(r[0]),text(r[1]),text(r[2]),money(r[3]),
                r[4]==null?"UNKNOWN":text(r[4]),text(r[5]),r[6]==null?BigDecimal.ZERO:money(r[6]),text(r[7]),
                text(r[8]),r[9]==null?null:((Number)r[9]).longValue(),r[10]==null?BigDecimal.ZERO:money(r[10]),
                r[11]==null?"UNMATCHED_PAYMENT":text(r[11]),timestamp(r[12])));
        return new PageImpl<>(result,pageable,totalElements);
    }
    private String text(Object v){return v==null?null:v.toString();}
    private BigDecimal money(Object v){return v==null?null:new BigDecimal(v.toString());}
    private Timestamp timestamp(Object v){if(v instanceof Timestamp t)return t;if(v instanceof java.time.LocalDateTime t)return Timestamp.valueOf(t);return v==null?null:Timestamp.valueOf(v.toString());}
}
