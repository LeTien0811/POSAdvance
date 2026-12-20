package com.posadvance.platform.order.internal.salesreturn.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Savepoint;
import java.util.UUID;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

/**
 * Kiểm chứng thật trên PostgreSQL sau V5_161: hoàn thuần nợ
 * (DEBT_ADJUSTMENT) và hoàn kết hợp (SPLIT) được phép ghi, nhưng SPLIT
 * vẫn bắt buộc quỹ + mã giao dịch cho phần chuyển khoản như
 * MANUAL_BANK_TRANSFER. CHECK chứng từ phải ở trạng thái đã validate
 * (convalidated=true, giữ mức V5_107 đã đạt), và một lần ghi SPLIT thiếu
 * chứng từ thật phải bị DB từ chối. Chỉ chạy khi có DB thử nghiệm riêng
 * qua POSADVANCE_TEST_PG_URL/USER/PASSWORD và Core đã chạy migration;
 * bị bỏ qua (skip) không phải PASS.
 */
class ReturnRefundMethodCheckPgTest {

    @Test
    void splitAndDebtAdjustmentAllowedButSplitStillNeedsTransferEvidence() throws Exception {
        String url = System.getenv("POSADVANCE_TEST_PG_URL");
        Assumptions.assumeTrue(url != null && !url.isBlank(),
                "Cần PostgreSQL thử nghiệm riêng qua POSADVANCE_TEST_PG_URL");
        String user = System.getenv().getOrDefault("POSADVANCE_TEST_PG_USER", "postgres");
        String password = System.getenv().getOrDefault("POSADVANCE_TEST_PG_PASSWORD", "");
        try (Connection c = DriverManager.getConnection(url, user, password)) {
            String method = constraintDef(c, "ck_return_cases_refund_method");
            assertTrue(method.contains("DEBT_ADJUSTMENT"), method);
            assertTrue(method.contains("SPLIT"), method);
            String evidence = constraintDef(c, "ck_return_cases_manual_refund_evidence");
            assertTrue(evidence.contains("SPLIT"), evidence);
            assertTrue(evidence.contains("refund_money_account_id"), evidence);
            assertTrue(evidence.contains("refund_external_reference"), evidence);
            assertTrue(constraintValidated(c, "ck_return_cases_manual_refund_evidence"),
                    "CHECK chứng từ phải convalidated=true sau V5_161");

            // Ghi thật một case SPLIT thiếu quỹ + mã giao dịch trong
            // transaction rồi rollback: DB phải từ chối bằng check_violation
            // của đúng CHECK chứng từ, không chỉ đúng định nghĩa trên giấy.
            c.setAutoCommit(false);
            try {
                Savepoint before = c.setSavepoint();
                SQLException rejected = assertThrows(SQLException.class, () -> {
                    try (var ps = c.prepareStatement("""
                            insert into order_schema.return_cases (
                                id, return_no, order_id, merchant_id, store_id,
                                return_status, refund_status, refund_requested,
                                requested_amount, approved_refund_amount,
                                approved_vat_amount, debt_adjusted_amount,
                                actual_refunded_amount, requested_by, requested_at,
                                refund_method, refund_money_account_id,
                                refund_external_reference)
                            values (?, ?, ?, 'pgtest-merchant', 'pgtest-store',
                                'REQUESTED', 'NOT_REQUESTED', true,
                                110000, 110000, 10000, 50000, 0,
                                'pgtest', now(), 'SPLIT', null, null)
                            """)) {
                        ps.setObject(1, UUID.randomUUID());
                        ps.setString(2, "PGTEST-" + UUID.randomUUID());
                        ps.setObject(3, UUID.randomUUID());
                        ps.executeUpdate();
                    }
                });
                assertEquals("23514", rejected.getSQLState(), rejected.getMessage());
                assertTrue(rejected.getMessage() != null
                                && rejected.getMessage()
                                        .contains("ck_return_cases_manual_refund_evidence"),
                        rejected.getMessage());
                c.rollback(before);
            } finally {
                c.rollback();
                c.setAutoCommit(true);
            }
        }
    }

    private String constraintDef(Connection c, String name) throws Exception {
        try (var ps = c.prepareStatement(
                "select pg_get_constraintdef(oid) from pg_constraint where conname = ?")) {
            ps.setString(1, name);
            try (var rs = ps.executeQuery()) {
                assertTrue(rs.next(), "Thiếu constraint " + name);
                return rs.getString(1);
            }
        }
    }

    private boolean constraintValidated(Connection c, String name) throws Exception {
        try (var ps = c.prepareStatement("""
                select convalidated from pg_constraint
                where conname = ?
                  and conrelid = 'order_schema.return_cases'::regclass
                """)) {
            ps.setString(1, name);
            try (var rs = ps.executeQuery()) {
                assertTrue(rs.next(), "Thiếu constraint " + name);
                return rs.getBoolean(1);
            }
        }
    }
}
