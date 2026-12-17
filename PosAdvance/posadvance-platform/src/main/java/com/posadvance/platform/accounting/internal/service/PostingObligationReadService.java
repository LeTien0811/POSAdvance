package com.posadvance.platform.accounting.internal.service;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Đọc nghĩa vụ ghi sổ để đối soát (DEC-ACC-02 / DEC-AUTH-11).
 * Chỉ đọc: quyền ACCOUNTING_RECONCILIATION tách khỏi ACCOUNTING_REPORT
 * (báo cáo) và ACCOUNTING_POSTING_RETRY (mutation thử lại).
 * Mọi truy vấn khóa merchant_id từ WorkingContext phía server,
 * không nhận merchantId từ client; nghĩa vụ của Merchant khác coi như
 * không tồn tại (404), không lộ tồn tại xuyên tenant.
 */
@Service
@Transactional(readOnly = true)
public class PostingObligationReadService {

    private static final String COLUMNS = """
            id, merchant_id, store_id, source_type, source_id, event_key, status,
            failure_reason, retry_count, journal_id, recognition_date, policy_version,
            total_amount, vat_amount, cash_payment, actor_id, created_at, updated_at
            """;

    private final JdbcTemplate jdbcTemplate;

    public PostingObligationReadService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /** Tóm tắt nghĩa vụ cho danh sách đối soát. */
    public record ObligationSummary(UUID id, String storeId, String sourceType, String sourceId,
                                    String eventKey, String status, int retryCount,
                                    UUID journalId, LocalDate recognitionDate,
                                    BigDecimal totalAmount, BigDecimal vatAmount,
                                    Instant createdAt, Instant updatedAt) {}

    /** Chi tiết nghĩa vụ gồm snapshot bất biến và lý do thất bại. */
    public record ObligationDetail(UUID id, String merchantId, String storeId, String sourceType,
                                   String sourceId, String eventKey, String status,
                                   String failureReason, int retryCount, UUID journalId,
                                   LocalDate recognitionDate, String policyVersion,
                                   BigDecimal totalAmount, BigDecimal vatAmount,
                                   Boolean cashPayment, String actorId,
                                   Instant createdAt, Instant updatedAt) {}

    public Page<ObligationSummary> list(String merchantId, String status, String sourceType,
                                        int page, int size) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 100);
        StringBuilder where = new StringBuilder(" WHERE merchant_id = ?");
        List<Object> args = new ArrayList<>(List.of(merchantId));
        if (status != null && !status.isBlank()) {
            // Chỉ nhận trạng thái hợp lệ theo CHECK V5_78, sai thì 400 thay vì im lặng trả rỗng.
            if (!List.of("PENDING", "POSTED", "FAILED").contains(status)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "status phải là PENDING, POSTED hoặc FAILED");
            }
            where.append(" AND status = ?");
            args.add(status);
        }
        if (sourceType != null && !sourceType.isBlank()) {
            where.append(" AND source_type = ?");
            args.add(sourceType);
        }
        Long total = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM accounting_schema.posting_obligations" + where,
                Long.class, args.toArray());
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(safeSize);
        pageArgs.add(safePage * safeSize);
        List<ObligationSummary> rows = jdbcTemplate.query(
                "SELECT " + COLUMNS + " FROM accounting_schema.posting_obligations" + where
                        + " ORDER BY created_at DESC LIMIT ? OFFSET ?",
                (rs, rowNum) -> summary(rs), pageArgs.toArray());
        return new PageImpl<>(rows, PageRequest.of(safePage, safeSize),
                total != null ? total : 0L);
    }

    public ObligationDetail detail(String merchantId, UUID id) {
        List<ObligationDetail> rows = jdbcTemplate.query(
                "SELECT " + COLUMNS + " FROM accounting_schema.posting_obligations"
                        + " WHERE id = ? AND merchant_id = ?",
                (rs, rowNum) -> detail(rs), id, merchantId);
        if (rows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                    "Không tìm thấy nghĩa vụ ghi sổ trong phạm vi Merchant hiện tại");
        }
        return rows.get(0);
    }

    private ObligationSummary summary(ResultSet rs) throws SQLException {
        return new ObligationSummary(
                rs.getObject("id", UUID.class), rs.getString("store_id"),
                rs.getString("source_type"), rs.getString("source_id"),
                rs.getString("event_key"), rs.getString("status"),
                rs.getInt("retry_count"), rs.getObject("journal_id", UUID.class),
                rs.getObject("recognition_date", LocalDate.class),
                rs.getBigDecimal("total_amount"), rs.getBigDecimal("vat_amount"),
                rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("updated_at").toInstant());
    }

    private ObligationDetail detail(ResultSet rs) throws SQLException {
        return new ObligationDetail(
                rs.getObject("id", UUID.class), rs.getString("merchant_id"),
                rs.getString("store_id"), rs.getString("source_type"),
                rs.getString("source_id"), rs.getString("event_key"),
                rs.getString("status"), rs.getString("failure_reason"),
                rs.getInt("retry_count"), rs.getObject("journal_id", UUID.class),
                rs.getObject("recognition_date", LocalDate.class),
                rs.getString("policy_version"), rs.getBigDecimal("total_amount"),
                rs.getBigDecimal("vat_amount"),
                rs.getObject("cash_payment", Boolean.class), rs.getString("actor_id"),
                rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("updated_at").toInstant());
    }
}
