package com.posadvance.platform.product.internal.vat;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import com.posadvance.platform.product.api.VatClassificationApi;
import com.posadvance.platform.product.api.VatClassificationApi.VatSummaryView;

import lombok.RequiredArgsConstructor;

/**
 * Luu tru JDBC phan loai thue GTGT dong (bang
 * product_schema.vat_classifications, V5_142). Chi query schema cua
 * module product; dem phu thuoc tren products cua cung module.
 */
@Repository
@RequiredArgsConstructor
public class VatClassificationStore {

    private final JdbcTemplate jdbc;

    private static final String COLUMNS = """
            code, legacy_enum_code, name, description, tax_treatment, rate_percent,
            einvoice_tax_code, effective_from, effective_to, status, version
            """;

    private static final RowMapper<VatSummaryView> MAPPER = (rs, rowNum) -> {
        BigDecimal ratePercent = rs.getBigDecimal("rate_percent");
        Date from = rs.getDate("effective_from");
        Date to = rs.getDate("effective_to");
        return new VatSummaryView(
                rs.getString("code"),
                rs.getString("legacy_enum_code"),
                rs.getString("name"),
                rs.getString("description"),
                rs.getString("tax_treatment"),
                ratePercent,
                VatClassificationApi.rateFractionOf(ratePercent),
                rs.getString("einvoice_tax_code"),
                from == null ? null : from.toLocalDate(),
                to == null ? null : to.toLocalDate(),
                rs.getString("status"),
                rs.getLong("version"),
                false,
                true);
    };

    public Optional<VatSummaryView> findByCode(String code) {
        List<VatSummaryView> rows = jdbc.query("""
                SELECT %s FROM product_schema.vat_classifications
                WHERE code = ?
                """.formatted(COLUMNS), MAPPER, code);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    /** Tim theo code moi hoac legacy_enum_code (khong phan biet hoa/thuong). */
    public Optional<VatSummaryView> findByCodeOrLegacy(String code) {
        List<VatSummaryView> rows = jdbc.query("""
                SELECT %s FROM product_schema.vat_classifications
                WHERE lower(code) = lower(?) OR lower(coalesce(legacy_enum_code, '')) = lower(?)
                """.formatted(COLUMNS), MAPPER, code, code);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    public boolean existsCodeIgnoreCase(String code) {
        Long count = jdbc.queryForObject("""
                SELECT count(*) FROM product_schema.vat_classifications
                WHERE lower(code) = lower(?)
                """, Long.class, code);
        return count != null && count > 0;
    }

    public List<VatSummaryView> search(String keyword, String status, String taxTreatment,
            int limit, int offset) {
        StringBuilder sql = new StringBuilder("""
                SELECT %s FROM product_schema.vat_classifications WHERE 1=1
                """.formatted(COLUMNS));
        List<Object> params = new ArrayList<>();
        appendFilters(sql, params, keyword, status, taxTreatment);
        sql.append(" ORDER BY code ASC LIMIT ? OFFSET ?");
        params.add(limit);
        params.add(offset);
        return jdbc.query(sql.toString(), MAPPER, params.toArray());
    }

    public long count(String keyword, String status, String taxTreatment) {
        StringBuilder sql = new StringBuilder(
                "SELECT count(*) FROM product_schema.vat_classifications WHERE 1=1");
        List<Object> params = new ArrayList<>();
        appendFilters(sql, params, keyword, status, taxTreatment);
        Long total = jdbc.queryForObject(sql.toString(), Long.class, params.toArray());
        return total == null ? 0L : total;
    }

    private void appendFilters(StringBuilder sql, List<Object> params, String keyword,
            String status, String taxTreatment) {
        if (keyword != null && !keyword.isBlank()) {
            String needle = keyword.trim().toLowerCase();
            sql.append(" AND (position(lower(cast(? as varchar)) in lower(code)) > 0"
                    + " OR position(lower(cast(? as varchar)) in lower(name)) > 0"
                    + " OR position(lower(cast(? as varchar)) in lower(coalesce(description, ''))) > 0"
                    + " OR position(lower(cast(? as varchar)) in lower(coalesce(einvoice_tax_code, ''))) > 0)");
            params.add(needle);
            params.add(needle);
            params.add(needle);
            params.add(needle);
        }
        if (status != null && !status.isBlank()) {
            sql.append(" AND status = ?");
            params.add(status.trim().toUpperCase());
        }
        if (taxTreatment != null && !taxTreatment.isBlank()) {
            sql.append(" AND tax_treatment = ?");
            params.add(taxTreatment.trim().toUpperCase());
        }
    }

    public void insert(String id, String code, String name, String description,
            String taxTreatment, BigDecimal ratePercent, String einvoiceTaxCode,
            LocalDate effectiveFrom, LocalDate effectiveTo, String actorMembershipId) {
        jdbc.update("""
                INSERT INTO product_schema.vat_classifications
                    (id, code, legacy_enum_code, name, description, tax_treatment,
                     rate_percent, einvoice_tax_code, effective_from, effective_to,
                     status, version, created_by, updated_by, created_at, updated_at)
                VALUES (?, ?, NULL, ?, ?, ?, ?, ?, ?, ?, 'ACTIVE', 0, ?, ?, now(), now())
                """, id, code, name, description, taxTreatment, ratePercent,
                einvoiceTaxCode,
                effectiveFrom == null ? null : Date.valueOf(effectiveFrom),
                effectiveTo == null ? null : Date.valueOf(effectiveTo),
                actorMembershipId, actorMembershipId);
    }

    public int updateMetadata(String code, long expectedVersion, String name,
            String description, String einvoiceTaxCode, LocalDate effectiveFrom,
            LocalDate effectiveTo, String actorMembershipId) {
        return jdbc.update("""
                UPDATE product_schema.vat_classifications
                SET name = ?, description = ?, einvoice_tax_code = ?,
                    effective_from = ?, effective_to = ?, version = version + 1,
                    updated_by = ?, updated_at = now()
                WHERE code = ? AND version = ?
                """, name, description, einvoiceTaxCode,
                effectiveFrom == null ? null : Date.valueOf(effectiveFrom),
                effectiveTo == null ? null : Date.valueOf(effectiveTo),
                actorMembershipId, code, expectedVersion);
    }

    public int updateStatus(String code, long expectedVersion, String status,
            String actorMembershipId) {
        return jdbc.update("""
                UPDATE product_schema.vat_classifications
                SET status = ?, version = version + 1, updated_by = ?, updated_at = now()
                WHERE code = ? AND version = ?
                """, status, actorMembershipId, code, expectedVersion);
    }

    public List<VatSummaryView> findByCodesOrLegacy(Collection<String> codes) {
        if (codes == null || codes.isEmpty()) {
            return List.of();
        }
        List<String> distinct = codes.stream().filter(c -> c != null && !c.isBlank())
                .map(c -> c.trim().toUpperCase()).distinct().toList();
        if (distinct.isEmpty()) {
            return List.of();
        }
        String placeholders = String.join(",", Collections.nCopies(distinct.size(), "?"));
        List<Object> params = new ArrayList<>();
        params.addAll(distinct);
        params.addAll(distinct);
        return jdbc.query("""
                SELECT %s FROM product_schema.vat_classifications
                WHERE upper(code) IN (%s)
                   OR upper(coalesce(legacy_enum_code, '')) IN (%s)
                """.formatted(COLUMNS, placeholders, placeholders), MAPPER, params.toArray());
    }

    /** ACTIVE + cua so hieu luc dong hai dau theo ngay truyen vao. */
    public List<VatSummaryView> findActiveEffective(LocalDate today, int limit) {
        return jdbc.query("""
                SELECT %s FROM product_schema.vat_classifications
                WHERE status = 'ACTIVE'
                  AND (effective_from IS NULL OR effective_from <= ?)
                  AND (effective_to IS NULL OR ? <= effective_to)
                ORDER BY code ASC LIMIT ?
                """.formatted(COLUMNS), MAPPER, Date.valueOf(today), Date.valueOf(today),
                limit);
    }

    /** Khoa FOR SHARE trong transaction cua caller. */
    public Optional<VatSummaryView> lockForShare(String code) {
        List<VatSummaryView> rows = jdbc.query("""
                SELECT %s FROM product_schema.vat_classifications
                WHERE lower(code) = lower(?)
                   OR lower(coalesce(legacy_enum_code, '')) = lower(?)
                FOR SHARE
                """.formatted(COLUMNS), MAPPER, code, code);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    /**
     * Dem toan bo Product ACTIVE gom mau initial_product=true va san
     * pham Merchant (Dot 3B Commit 2a, muc 5.2) theo ca code moi tren
     * vat_classification_code lan legacy tren vat_classification cu
     * trong giai doan chuyen doi; mot Product khop ca hai cot chi dem
     * mot lan.
     */
    public long countActiveDependencies(String code, String legacyEnumCode) {
        // Ma VAT moi (legacy_enum_code NULL, vd TESST) khong duoc truyen
        // tham so null vao "? IS NOT NULL": PostgreSQL khong suy ra duoc
        // kieu du lieu cua tham so va tra DB_500 khi doi trang thai.
        // Dung SQL rieng theo co/khong co legacy, khong truyen null.
        boolean hasLegacy = legacyEnumCode != null && !legacyEnumCode.isBlank()
                && !legacyEnumCode.equalsIgnoreCase(code);
        Long count = hasLegacy
                ? jdbc.queryForObject("""
                        SELECT count(*) FROM product_schema.products
                        WHERE status = 'ACTIVE'
                          AND (upper(vat_classification_code) IN (upper(?), upper(?))
                               OR upper(vat_classification) IN (upper(?), upper(?)))
                        """, Long.class, code, legacyEnumCode, code, legacyEnumCode)
                : jdbc.queryForObject("""
                        SELECT count(*) FROM product_schema.products
                        WHERE status = 'ACTIVE'
                          AND (upper(vat_classification_code) = upper(?)
                               OR upper(vat_classification) = upper(?))
                        """, Long.class, code, code);
        return count == null ? 0L : count;
    }

    /** So phu thuoc theo tung gia tri vat_classification (mot query/trang). */
    public Map<String, Long> dependencyCountsByValue(Collection<String> values) {
        if (values == null || values.isEmpty()) {
            return Map.of();
        }
        List<String> distinct = values.stream().filter(v -> v != null && !v.isBlank())
                .map(v -> v.trim().toUpperCase()).distinct().toList();
        if (distinct.isEmpty()) {
            return Map.of();
        }
        String placeholders = String.join(",", Collections.nCopies(distinct.size(), "?"));
        Map<String, Long> result = new HashMap<>();
        List<Object> params = new ArrayList<>(distinct);
        params.addAll(distinct);
        jdbc.query("""
                SELECT value, count(*) AS total FROM (
                    SELECT upper(vat_classification_code) AS value
                    FROM product_schema.products
                    WHERE status = 'ACTIVE'
                      AND upper(vat_classification_code) IN (%s)
                    UNION ALL
                    SELECT upper(vat_classification) AS value
                    FROM product_schema.products
                    WHERE status = 'ACTIVE'
                      AND upper(vat_classification) IN (%s)
                      AND upper(coalesce(vat_classification_code, ''))
                          <> upper(vat_classification)
                ) values_in_use
                GROUP BY value
                """.formatted(placeholders, placeholders), rs -> {
            result.put(rs.getString("value"), rs.getLong("total"));
        }, params.toArray());
        return result;
    }

    /** Ghi vat_classification_audit cung transaction voi mutation. */
    public void insertAudit(String actorMembershipId, String action, String entityCode,
            String reason, String beforeState, String afterState, String correlationId) {
        jdbc.update("""
                INSERT INTO product_schema.vat_classification_audit
                    (audit_id, actor_membership_id, actor_domain, context_type, context_id,
                     merchant_id, action, entity_code, source, reason,
                     before_state, after_state, correlation_id, created_at)
                VALUES (?, ?, 'SYSTEM', 'SYSTEM', NULL, NULL, ?, ?, 'SYSTEM', ?,
                        CAST(? AS jsonb), CAST(? AS jsonb), ?, now())
                """, UUID.randomUUID().toString(), actorMembershipId, action, entityCode,
                reason, beforeState, afterState, correlationId);
    }
}
