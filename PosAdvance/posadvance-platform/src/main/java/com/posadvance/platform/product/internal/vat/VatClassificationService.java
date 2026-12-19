package com.posadvance.platform.product.internal.vat;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.product.api.VatClassificationApi;


/**
 * Nghiep vu phan loai thue GTGT dong (Dot 3A Commit 2b): System CRUD
 * metadata, bat bien code/tax_treatment/rate_percent, cua so hieu luc
 * dong hai dau Asia/Ho_Chi_Minh, dependency theo code + legacy, audit
 * cung transaction, Customer chi doc danh sach hieu luc.
 */
@Service
public class VatClassificationService implements VatClassificationApi {

    static final ZoneId TAX_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final Set<String> TREATMENTS =
            Set.of("TAXABLE", "EXEMPT", "NOT_DECLARED");
    private static final int ACTIVE_LIMIT = 500;

    private final VatClassificationStore store;
    private final CurrentActorContextProvider actorProvider;

    /** Clock bat bien; constructor phu nhan Clock co dinh de test bien ngay on dinh. */
    private final Clock clock;

    @Autowired
    public VatClassificationService(VatClassificationStore store,
            CurrentActorContextProvider actorProvider) {
        this(store, actorProvider, Clock.system(TAX_ZONE));
    }

    public VatClassificationService(VatClassificationStore store,
            CurrentActorContextProvider actorProvider, Clock clock) {
        this.store = store;
        this.actorProvider = actorProvider;
        this.clock = clock;
    }

    public record PagedVat(List<VatSummaryView> content, long totalElements,
            int page, int size) {
    }

    public record CreateVatCommand(
            String code,
            String name,
            String description,
            String taxTreatment,
            BigDecimal ratePercent,
            String einvoiceTaxCode,
            LocalDate effectiveFrom,
            LocalDate effectiveTo,
            String reason) {
    }

    /**
     * Sua metadata: code/taxTreatment/ratePercent gui kem chi de doi
     * chieu bat bien (khac gia tri hien tai thi 400), khong bao gio ghi.
     */
    public record UpdateVatCommand(
            Long version,
            Long expectedVersion,
            String code,
            String name,
            String description,
            String taxTreatment,
            BigDecimal ratePercent,
            String einvoiceTaxCode,
            LocalDate effectiveFrom,
            LocalDate effectiveTo,
            Boolean clearEffectiveFrom,
            Boolean clearEffectiveTo,
            String reason) {

        long requireExpectedVersion() {
            Long effective = expectedVersion != null ? expectedVersion : version;
            if (effective == null) {
                throw new BusinessException("EXPECTED_VERSION_REQUIRED",
                        HttpStatus.BAD_REQUEST);
            }
            return effective;
        }
    }

    // --- System Portal CRUD ---

    @Transactional(readOnly = true)
    public PagedVat listForSystem(String keyword, String status, String taxTreatment,
            int page, int size) {
        requireSystemActor();
        int validPage = Math.max(0, page);
        int validSize = Math.min(Math.max(1, size), 100);
        List<VatSummaryView> items = enrichFlags(store.search(
                keyword, status, taxTreatment, validSize, validPage * validSize));
        return new PagedVat(items, store.count(keyword, status, taxTreatment),
                validPage, validSize);
    }

    @Transactional(readOnly = true)
    public long dependenciesForSystem(String code) {
        requireSystemActor();
        VatSummaryView existing = requireExisting(code);
        return store.countActiveDependencies(existing.code(), existing.legacyEnumCode());
    }

    @Transactional
    public VatSummaryView createVat(CreateVatCommand cmd) {
        if (cmd == null) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        CurrentActorContext actor = requireSystemActor();
        String reason = requireSystemReason(cmd.reason());
        String code = normalizeCode(cmd.code());
        String name = requireNonBlank(cmd.name(), 120);
        String treatment = normalizeTreatment(cmd.taxTreatment());
        BigDecimal rate = validateRate(treatment, cmd.ratePercent());
        String description = normalizeOptionalText(cmd.description(), 2000);
        String einvoice = normalizeOptionalText(cmd.einvoiceTaxCode(), 32);
        validateWindow(cmd.effectiveFrom(), cmd.effectiveTo());
        if (store.existsCodeIgnoreCase(code)) {
            throw new BusinessException("VAT_CODE_ALREADY_EXISTS", HttpStatus.CONFLICT);
        }
        try {
            store.insert(UUID.randomUUID().toString(), code, name, description, treatment,
                    rate, einvoice, cmd.effectiveFrom(), cmd.effectiveTo(),
                    actor.membershipId());
        } catch (DuplicateKeyException ex) {
            throw new BusinessException("VAT_CODE_ALREADY_EXISTS", HttpStatus.CONFLICT);
        }
        VatSummaryView created = store.findByCode(code).orElseThrow()
                .withDependencyFlags(false);
        audit(actor, "CREATE", null, created, reason);
        return created;
    }

    @Transactional
    public VatSummaryView updateVat(String code, UpdateVatCommand cmd) {
        if (cmd == null) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        CurrentActorContext actor = requireSystemActor();
        String reason = requireSystemReason(cmd.reason());
        long expectedVersion = cmd.requireExpectedVersion();
        VatSummaryView existing = requireExisting(code);
        if (cmd.code() != null && !cmd.code().isBlank()
                && !normalizeCode(cmd.code()).equals(existing.code())) {
            throw immutable();
        }
        if (cmd.taxTreatment() != null && !cmd.taxTreatment().isBlank()
                && !normalizeTreatment(cmd.taxTreatment()).equals(existing.taxTreatment())) {
            throw immutable();
        }
        if (cmd.ratePercent() != null
                && (existing.ratePercent() == null
                        || cmd.ratePercent().compareTo(existing.ratePercent()) != 0)) {
            throw immutable();
        }
        String name = requireNonBlank(cmd.name(), 120);
        String description = cmd.description() == null ? existing.description()
                : normalizeOptionalText(cmd.description(), 2000);
        String einvoice = cmd.einvoiceTaxCode() == null ? existing.einvoiceTaxCode()
                : normalizeOptionalText(cmd.einvoiceTaxCode(), 32);
        // null = giu nguyen; clear* = xoa han moc hieu luc.
        LocalDate effectiveFrom = Boolean.TRUE.equals(cmd.clearEffectiveFrom()) ? null
                : cmd.effectiveFrom() == null ? existing.effectiveFrom()
                : cmd.effectiveFrom();
        LocalDate effectiveTo = Boolean.TRUE.equals(cmd.clearEffectiveTo()) ? null
                : cmd.effectiveTo() == null ? existing.effectiveTo() : cmd.effectiveTo();
        validateWindow(effectiveFrom, effectiveTo);
        long dependencies = store.countActiveDependencies(
                existing.code(), existing.legacyEnumCode());
        boolean fromChanged = !java.util.Objects.equals(effectiveFrom, existing.effectiveFrom());
        if (fromChanged && dependencies > 0) {
            throw new BusinessException("VAT_EFFECTIVE_FROM_LOCKED", HttpStatus.CONFLICT,
                    "VAT_EFFECTIVE_FROM_LOCKED",
                    Map.of("code", existing.code(), "dependencyCount", dependencies));
        }
        int updated = store.updateMetadata(existing.code(), expectedVersion, name,
                description, einvoice, effectiveFrom, effectiveTo, actor.membershipId());
        if (updated == 0) {
            throw new BusinessException("VAT_VERSION_CONFLICT", HttpStatus.CONFLICT);
        }
        VatSummaryView after = store.findByCode(existing.code()).orElseThrow()
                .withDependencyFlags(dependencies > 0);
        audit(actor, "UPDATE", existing, after, reason);
        return after;
    }

    @Transactional
    public VatSummaryView changeVatStatus(String code, String targetStatus,
            Long expectedVersion, String reason) {
        CurrentActorContext actor = requireSystemActor();
        String validReason = requireSystemReason(reason);
        if (expectedVersion == null) {
            throw new BusinessException("EXPECTED_VERSION_REQUIRED", HttpStatus.BAD_REQUEST);
        }
        String status = normalizeStatus(targetStatus);
        VatSummaryView existing = requireExisting(code);
        long dependencies = store.countActiveDependencies(
                existing.code(), existing.legacyEnumCode());
        if ("INACTIVE".equals(status) && "ACTIVE".equals(existing.status())
                && dependencies > 0) {
            throw new BusinessException("VAT_HAS_DEPENDENCIES", HttpStatus.CONFLICT,
                    "VAT_HAS_DEPENDENCIES",
                    Map.of("code", existing.code(), "dependencyCount", dependencies,
                            "totalCount", dependencies));
        }
        int updated = store.updateStatus(existing.code(), expectedVersion, status,
                actor.membershipId());
        if (updated == 0) {
            throw new BusinessException("VAT_VERSION_CONFLICT", HttpStatus.CONFLICT);
        }
        VatSummaryView after = store.findByCode(existing.code()).orElseThrow()
                .withDependencyFlags(dependencies > 0);
        audit(actor, "STATUS_CHANGE", existing, after, validReason);
        return after;
    }

    // --- Customer chi doc ---

    @Transactional(readOnly = true)
    public List<VatSummaryView> listActiveForCustomer() {
        requireCustomerActor();
        return findAllActiveVatClassifications();
    }

    /** Customer ghi VAT luon 403: chi System Portal quan tri. */
    public VatSummaryView rejectCustomerWrite() {
        requireCustomerActor();
        throw new BusinessException("VAT_SYSTEM_ONLY", HttpStatus.FORBIDDEN);
    }

    // --- VatClassificationApi ---

    @Override
    @Transactional(readOnly = true)
    public Map<String, VatSummaryView> findSummariesByCodes(Collection<String> codes) {
        if (codes == null || codes.isEmpty()) {
            return Map.of();
        }
        List<VatSummaryView> rows = enrichFlags(store.findByCodesOrLegacy(codes));
        Map<String, VatSummaryView> result = new HashMap<>();
        for (VatSummaryView row : rows) {
            result.put(row.code(), row);
            if (row.legacyEnumCode() != null) {
                result.put(row.legacyEnumCode(), row);
            }
        }
        return Map.copyOf(result);
    }

    @Override
    @Transactional(readOnly = true)
    public List<VatSummaryView> findAllActiveVatClassifications() {
        return enrichFlags(store.findActiveEffective(today(), ACTIVE_LIMIT));
    }

    @Override
    @Transactional
    public VatSummaryView lockAndValidateActiveVat(String code) {
        String normalized = normalizeCode(code);
        VatSummaryView row = store.lockForShare(normalized)
                .orElseThrow(() -> new BusinessException("VAT_NOT_FOUND",
                        HttpStatus.BAD_REQUEST));
        if (!"ACTIVE".equals(row.status())) {
            throw new BusinessException("VAT_INACTIVE", HttpStatus.CONFLICT);
        }
        LocalDate today = today();
        if ((row.effectiveFrom() != null && today.isBefore(row.effectiveFrom()))
                || (row.effectiveTo() != null && today.isAfter(row.effectiveTo()))) {
            throw new BusinessException("VAT_NOT_EFFECTIVE", HttpStatus.CONFLICT);
        }
        return row.withDependencyFlags(
                store.countActiveDependencies(row.code(), row.legacyEnumCode()) > 0);
    }

    @Override
    @Transactional(readOnly = true)
    public long countActiveVatDependencies(String code) {
        VatSummaryView existing = store.findByCodeOrLegacy(normalizeCode(code))
                .orElseThrow(() -> new BusinessException("VAT_NOT_FOUND",
                        HttpStatus.NOT_FOUND));
        return store.countActiveDependencies(existing.code(), existing.legacyEnumCode());
    }

    /** Ngay hieu luc theo Asia/Ho_Chi_Minh (Clock tiem duoc khi test). */
    LocalDate today() {
        return LocalDate.now(clock.withZone(TAX_ZONE));
    }

    // --- Helpers ---

    private List<VatSummaryView> enrichFlags(List<VatSummaryView> rows) {
        if (rows.isEmpty()) {
            return rows;
        }
        List<String> values = new ArrayList<>();
        for (VatSummaryView row : rows) {
            values.add(row.code());
            if (row.legacyEnumCode() != null) {
                values.add(row.legacyEnumCode());
            }
        }
        Map<String, Long> counts = store.dependencyCountsByValue(values);
        return rows.stream().map(row -> {
            long total = counts.getOrDefault(row.code(), 0L)
                    + (row.legacyEnumCode() == null ? 0L
                            : counts.getOrDefault(row.legacyEnumCode(), 0L));
            // KCT/KKKNT code trung legacy: khong dem doi.
            if (row.code().equals(row.legacyEnumCode())) {
                total = counts.getOrDefault(row.code(), 0L);
            }
            return row.withDependencyFlags(total > 0);
        }).toList();
    }

    private VatSummaryView requireExisting(String code) {
        return store.findByCode(normalizeCode(code))
                .orElseThrow(() -> new BusinessException("VAT_NOT_FOUND",
                        HttpStatus.NOT_FOUND));
    }

    private CurrentActorContext requireSystemActor() {
        CurrentActorContext actor = actorProvider.current();
        if (actor == null
                || actor.membershipDomain() != MembershipDomain.SYSTEM
                || !"SYSTEM".equals(actor.membershipScope())
                || actor.membershipId() == null || actor.membershipId().isBlank()) {
            throw new BusinessException("SYSTEM_PERMISSION_DENIED", HttpStatus.FORBIDDEN);
        }
        return actor;
    }

    private CurrentActorContext requireCustomerActor() {
        CurrentActorContext actor = actorProvider.current();
        if (actor == null
                || actor.membershipDomain() == MembershipDomain.SYSTEM
                || actor.membershipId() == null || actor.membershipId().isBlank()) {
            throw new BusinessException("VAT_ACCESS_DENIED", HttpStatus.FORBIDDEN);
        }
        return actor;
    }

    private BusinessException immutable() {
        return new BusinessException("VAT_IMMUTABLE_FIELD", HttpStatus.BAD_REQUEST);
    }

    private BigDecimal validateRate(String treatment, BigDecimal ratePercent) {
        if ("TAXABLE".equals(treatment)) {
            if (ratePercent == null
                    || ratePercent.signum() < 0
                    || ratePercent.compareTo(new BigDecimal("100")) > 0
                    || Math.max(0, ratePercent.stripTrailingZeros().scale()) > 2) {
                throw new BusinessException("VAT_RATE_INVALID", HttpStatus.BAD_REQUEST);
            }
            return ratePercent.setScale(2);
        }
        if (ratePercent != null) {
            throw new BusinessException("VAT_RATE_INVALID", HttpStatus.BAD_REQUEST);
        }
        return null;
    }

    private void validateWindow(LocalDate from, LocalDate to) {
        if (from != null && to != null && to.isBefore(from)) {
            throw new BusinessException("VAT_EFFECTIVE_WINDOW_INVALID",
                    HttpStatus.BAD_REQUEST);
        }
    }

    private String normalizeCode(String code) {
        if (code == null || code.isBlank()) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        String normalized = code.trim().toUpperCase(Locale.ROOT);
        if (!normalized.matches("^[A-Z0-9_]{1,32}$")) {
            throw new BusinessException("VAT_CODE_INVALID", HttpStatus.BAD_REQUEST);
        }
        return normalized;
    }

    private String normalizeTreatment(String treatment) {
        if (treatment == null || treatment.isBlank()) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        String normalized = treatment.trim().toUpperCase(Locale.ROOT);
        if (!TREATMENTS.contains(normalized)) {
            throw new BusinessException("VAT_TREATMENT_INVALID", HttpStatus.BAD_REQUEST);
        }
        return normalized;
    }

    private String normalizeStatus(String status) {
        if (status == null || status.isBlank()) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        String normalized = status.trim().toUpperCase(Locale.ROOT);
        if (!"ACTIVE".equals(normalized) && !"INACTIVE".equals(normalized)) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        return normalized;
    }

    private String requireNonBlank(String value, int maxLen) {
        if (value == null || value.isBlank() || value.trim().length() > maxLen) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        return value.trim();
    }

    private String normalizeOptionalText(String value, int maxLen) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.length() > maxLen) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        return trimmed;
    }

    private String requireSystemReason(String reason) {
        String trimmed = reason == null ? "" : reason.trim();
        if (trimmed.isEmpty() || trimmed.length() > 500) {
            throw new BusinessException("REASON_REQUIRED", HttpStatus.BAD_REQUEST);
        }
        return trimmed;
    }

    private void audit(CurrentActorContext actor, String action, VatSummaryView before,
            VatSummaryView after, String reason) {
        store.insertAudit(actor.membershipId(), action, after.code(), reason,
                snapshot(before), snapshot(after), correlationId());
    }

    private String correlationId() {
        String value = MDC.get("correlationId");
        return value != null && !value.isBlank() ? value.trim() : null;
    }

    private String snapshot(VatSummaryView vat) {
        if (vat == null) {
            return "{}";
        }
        StringBuilder json = new StringBuilder("{");
        appendText(json, "code", vat.code());
        appendText(json, "legacyEnumCode", vat.legacyEnumCode());
        appendText(json, "name", vat.name());
        appendText(json, "taxTreatment", vat.taxTreatment());
        appendText(json, "einvoiceTaxCode", vat.einvoiceTaxCode());
        appendText(json, "status", vat.status());
        appendRaw(json, "ratePercent",
                vat.ratePercent() == null ? null : vat.ratePercent().toPlainString());
        appendRaw(json, "version", vat.version());
        return json.append('}').toString();
    }

    private void appendText(StringBuilder json, String field, String value) {
        if (json.length() > 1) {
            json.append(',');
        }
        json.append('"').append(field).append("\":");
        if (value == null) {
            json.append("null");
        } else {
            json.append('"').append(escapeJson(value)).append('"');
        }
    }

    private void appendRaw(StringBuilder json, String field, Object value) {
        if (json.length() > 1) {
            json.append(',');
        }
        json.append('"').append(field).append("\":")
                .append(value == null ? "null" : value.toString());
    }

    private String escapeJson(String value) {
        StringBuilder escaped = new StringBuilder(value.length());
        for (char ch : value.toCharArray()) {
            switch (ch) {
                case '"' -> escaped.append("\\\"");
                case '\\' -> escaped.append("\\\\");
                case '\n' -> escaped.append("\\n");
                case '\r' -> escaped.append("\\r");
                case '\t' -> escaped.append("\\t");
                default -> {
                    if (ch < 0x20) {
                        escaped.append(String.format("\\u%04x", (int) ch));
                    } else {
                        escaped.append(ch);
                    }
                }
            }
        }
        return escaped.toString();
    }
}
